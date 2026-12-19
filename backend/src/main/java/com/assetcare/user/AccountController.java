package com.assetcare.user;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.RateLimited;
import com.assetcare.common.Tokens;
import com.assetcare.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A person's right to take their data and to leave. */
@RestController
@RequestMapping("/api/v1/users/me")
class AccountController {
    record CloseRequest(@NotNull @Size(max = 128) String password) {}

    private final JdbcClient db;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final AuditLogRepository audit;

    AccountController(JdbcClient db, UserRepository users, PasswordEncoder passwords, AuditLogRepository audit) {
        this.db = db;
        this.users = users;
        this.passwords = passwords;
        this.audit = audit;
    }

    /** Data about the person. Each asset's full record is exported through its passport. */
    @RateLimited
    @GetMapping("/export")
    ResponseEntity<Map<String, Object>> export(@AuthenticationPrincipal AuthUser user) {
        var data = new LinkedHashMap<String, Object>();
        data.put("exportedAt", Instant.now().toString());
        data.put("profile", rows("""
                select email, display_name, language, currency, time_zone, date_format, units, theme, large_text,
                    reduced_motion, home_layout, created_at::text from users
                where id = ?""", user));
        data.put("workspaces", rows("""
                select w.id, w.name, w.type::text, m.role::text from workspace_member m
                join workspace w on w.id = m.workspace_id where m.user_id = ?""", user));
        data.put("assets", rows("""
                select a.id, a.workspace_id, a.name, a.brand, a.model, a.serial_number from asset a
                join workspace_member m on m.workspace_id = a.workspace_id
                where m.user_id = ? and m.role = 'OWNER'""", user));
        data.put("openedAssets", rows("""
                select asset_id, views, last_viewed_at::text from asset_view where user_id = ?""", user));
        data.put("consents", rows("""
                select purpose, granted, recorded_at::text from user_consent where user_id = ? order by id""", user));
        data.put("sessions", rows("""
                select user_agent, ip_address, created_at::text, last_used_at::text from session
                where user_id = ?""", user));
        data.put("activity", rows("""
                select action, ip_address, created_at::text from audit_log where actor_id = ?
                order by created_at""", user));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("assetcare-account.json").build().toString())
                .body(data);
    }

    /**
     * Removes who the person is and every way of signing in. Asset records stay, because they are
     * history that later owners and the business rely on. This cannot be undone.
     */
    @RateLimited
    @PostMapping("/close") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void close(@AuthenticationPrincipal AuthUser auth, @Valid @RequestBody CloseRequest body) {
        var user = users.findById(auth.id()).orElseThrow();
        if (!passwords.matches(body.password(), user.getPasswordHash())) {
            throw Errors.badRequest("Password is incorrect");
        }
        var stranded = db.sql("""
                select w.name from workspace_member m join workspace w on w.id = m.workspace_id
                where m.user_id = :user and m.role = 'OWNER'
                    and exists (select 1 from workspace_member o
                        where o.workspace_id = w.id and o.user_id <> :user)
                    and not exists (select 1 from workspace_member o
                        where o.workspace_id = w.id and o.user_id <> :user and o.role = 'OWNER')""")
                .param("user", auth.id()).query(String.class).list();
        if (!stranded.isEmpty()) {
            throw Errors.conflict("Make someone else an owner first: " + String.join(", ", stranded));
        }
        for (var sql : List.of(
                "delete from device_token where user_id = ?",
                "delete from user_consent where user_id = ?",
                "delete from session where user_id = ?",
                "delete from mfa_recovery_code where user_id = ?",
                "update users set mfa_enabled = false, mfa_secret = null where id = ?",
                "delete from auth_token where user_id = ?",
                "delete from idempotency_key where user_id = ?",
                "delete from notification where user_id = ?",
                "delete from saved_filter where user_id = ?",
                "delete from asset_view where user_id = ?",
                "update api_key set revoked_at = now() where created_by_id = ? and revoked_at is null",
                // Outside addresses must not keep receiving events from a workspace nobody can see.
                """
                delete from webhook where workspace_id in (select workspace_id from workspace_member m
                    where user_id = ? and not exists (select 1 from workspace_member o
                        where o.workspace_id = m.workspace_id and o.user_id <> m.user_id))""",
                "delete from workspace_member where user_id = ?")) {
            db.sql(sql).param(auth.id()).update();
        }
        db.sql("""
                update users set email = 'closed-' || id || '@closed.invalid', display_name = 'Closed account',
                    password_hash = ?, status = 'DEACTIVATED', email_verified_at = null, updated_at = now()
                where id = ?""")
                .params(passwords.encode(Tokens.random()), auth.id()).update();
        audit.save(AuditLog.of("user.closed", auth.id()));
    }

    private List<Map<String, Object>> rows(String sql, AuthUser user) {
        return db.sql(sql).param(user.id()).query().listOfRows();
    }
}
