package com.assetcare.admin;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.auth.Mfa;
import com.assetcare.common.Errors;
import com.assetcare.security.AuthUser;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Running the service: who is using it, and stopping or helping an account. It never shows what
 * people keep in their workspaces.
 */
@RestController
@RequestMapping("/api/v1/admin")
class AdminController {
    record Overview(long users, long activeUsers, long workspaces, long assets, long documents, long storedBytes,
            long pendingEmails) {}

    record UserRow(UUID id, String email, String displayName, String status, boolean verified, boolean mfa,
            long workspaces, Instant createdAt, Instant lastSeenAt) {}

    record Page(List<UserRow> items, long total) {}

    private final JdbcClient db;
    private final Mfa mfa;
    private final AuditLogRepository audit;
    private final List<String> admins;

    AdminController(JdbcClient db, Mfa mfa, AuditLogRepository audit,
            @Value("${app.admin-emails:}") String adminEmails) {
        this.db = db;
        this.mfa = mfa;
        this.audit = audit;
        this.admins = Arrays.stream(adminEmails.split(","))
                .map(e -> e.strip().toLowerCase(Locale.ROOT)).filter(e -> !e.isEmpty()).toList();
    }

    /** Everyone else is told there is nothing here. */
    private void require(AuthUser user) {
        var email = admins.isEmpty() ? null : db.sql("""
                select lower(email) from users where id = ? and email_verified_at is not null and status = 'ACTIVE'""")
                .param(user.id()).query(String.class).optional().orElse(null);
        if (email == null || !admins.contains(email)) throw Errors.notFound("Not found");
        if (!mfa.enabled(user.id())) {
            throw Errors.forbidden("Turn on two-step sign-in to use administration");
        }
    }

    record Verification(UUID userId, String email, String providerName, String organisation, String evidence,
            String status, String note) {}

    record Decision(
            @jakarta.validation.constraints.NotNull
            @jakarta.validation.constraints.Pattern(regexp = "IDENTITY_VERIFIED|ORGANISATION_VERIFIED|REJECTED")
            String status,
            /** What was checked, or why not. */
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 500) String note) {}

    @GetMapping("/provider-verifications")
    List<Verification> verifications(@AuthenticationPrincipal AuthUser user) {
        require(user);
        return db.sql("""
                select v.user_id, u.email, v.provider_name, v.organisation, v.evidence, v.status, v.note
                from provider_verification v join users u on u.id = v.user_id
                order by v.status = 'PENDING' desc, v.requested_at desc limit 200""")
                .query(Verification.class).list();
    }

    @PostMapping("/provider-verifications/{userId}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void decide(@AuthenticationPrincipal AuthUser user, @PathVariable UUID userId,
            @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody Decision body) {
        require(user);
        // Nobody vouches for themselves.
        if (userId.equals(user.id())) throw Errors.badRequest("Another administrator must check your own request");
        if (db.sql("""
                update provider_verification set status = ?, note = ?, decided_by_id = ?, decided_at = now()
                where user_id = ?""")
                .params(body.status(), body.note(), user.id(), userId).update() == 0) {
            throw Errors.notFound("Request not found");
        }
        audit.save(AuditLog.of("provider." + body.status().toLowerCase(Locale.ROOT), user.id()).target(userId));
    }

    @GetMapping("/overview")
    Overview overview(@AuthenticationPrincipal AuthUser user) {
        require(user);
        return db.sql("""
                select (select count(*) from users) as users,
                    (select count(distinct user_id) from session where last_used_at > now() - interval '30 days') as active_users,
                    (select count(*) from workspace) as workspaces,
                    (select count(*) from asset) as assets,
                    (select count(*) from document) as documents,
                    (select coalesce(sum(size_bytes), 0) from document_version) as stored_bytes,
                    (select count(*) from notification where email_pending) as pending_emails""")
                .query(Overview.class).single();
    }

    @GetMapping("/users")
    Page users(@AuthenticationPrincipal AuthUser user, @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page) {
        require(user);
        var like = "%" + q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var items = db.sql("""
                select u.id, u.email, u.display_name, u.status::text as status,
                    u.email_verified_at is not null as verified, u.mfa_enabled as mfa,
                    (select count(*) from workspace_member m where m.user_id = u.id) as workspaces,
                    u.created_at,
                    (select max(last_used_at) from session s where s.user_id = u.id) as last_seen_at
                from users u where u.email ilike :q or u.display_name ilike :q
                order by u.created_at desc, u.id limit 50 offset :offset""")
                .param("q", like).param("offset", Math.max(page, 0) * 50L).query(UserRow.class).list();
        var total = db.sql("select count(*) from users where email ilike :q or display_name ilike :q")
                .param("q", like).query(Long.class).single();
        return new Page(items, total);
    }

    @PostMapping("/users/{id}/suspend") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void suspend(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        require(user);
        if (id.equals(user.id())) throw Errors.badRequest("You cannot suspend yourself");
        change(id, "update users set status = 'SUSPENDED', updated_at = now() where id = ? and status = 'ACTIVE'");
        db.sql("delete from session where user_id = ?").param(id).update();
        record(user, id, "admin.user_suspended");
    }

    @PostMapping("/users/{id}/restore") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void restore(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        require(user);
        change(id, "update users set status = 'ACTIVE', updated_at = now() where id = ? and status = 'SUSPENDED'");
        record(user, id, "admin.user_restored");
    }

    /** For someone who lost their phone and recovery codes. Confirm who they are first. */
    @PostMapping("/users/{id}/reset-mfa") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void resetMfa(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        require(user);
        if (!mfa.enabled(id)) throw Errors.conflict("Two-step sign-in is not on for this account");
        mfa.disable(id);
        db.sql("delete from session where user_id = ?").param(id).update();
        record(user, id, "admin.mfa_reset");
    }

    @GetMapping("/audit")
    List<Map<String, Object>> events(@AuthenticationPrincipal AuthUser user) {
        require(user);
        return db.sql("""
                select l.created_at::text as "at", l.action, u.email as actor, l.ip_address as "ip"
                from audit_log l left join users u on u.id = l.actor_id
                where l.action like 'auth.%' or l.action like 'admin.%' or l.action like 'user.%'
                order by l.created_at desc limit 100""")
                .query().listOfRows();
    }

    private void change(UUID id, String sql) {
        if (db.sql(sql).param(id).update() == 0) throw Errors.conflict("The account is not in a state for that");
    }

    private void record(AuthUser admin, UUID target, String action) {
        audit.save(AuditLog.of(action, admin.id()).target(target));
    }
}
