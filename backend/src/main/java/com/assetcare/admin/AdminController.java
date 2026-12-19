package com.assetcare.admin;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.auth.Mfa;
import com.assetcare.common.Errors;
import com.assetcare.common.Usage;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    private final List<String> support;
    private final Usage usage;
    private final boolean emailOn;
    private final boolean pushOn;

    AdminController(JdbcClient db, Mfa mfa, AuditLogRepository audit,
            Usage usage, @Value("${app.admin-emails:}") String adminEmails,
            @Value("${app.support-emails:}") String supportEmails, @Value("${spring.mail.host:}") String mailHost,
            @Value("${app.fcm.credentials:}") String pushCredentials) {
        this.db = db;
        this.mfa = mfa;
        this.audit = audit;
        this.admins = emails(adminEmails);
        this.support = emails(supportEmails);
        this.usage = usage;
        this.emailOn = !mailHost.isBlank();
        this.pushOn = !pushCredentials.isBlank();
    }

    private static List<String> emails(String list) {
        return Arrays.stream(list.split(","))
                .map(e -> e.strip().toLowerCase(Locale.ROOT)).filter(e -> !e.isEmpty()).toList();
    }

    /** Everyone else is told there is nothing here. */
    private void require(AuthUser user) {
        if (!"ADMIN".equals(role(user))) throw Errors.notFound("Not found");
    }

    /** Support staff get the requests and nothing else. */
    private void requireSupport(AuthUser user) {
        role(user);
    }

    private String role(AuthUser user) {
        var email = db.sql("""
                select lower(email) from users where id = ? and email_verified_at is not null and status = 'ACTIVE'""")
                .param(user.id()).query(String.class).optional().orElse("");
        var role = admins.contains(email) ? "ADMIN" : support.contains(email) ? "SUPPORT" : null;
        if (role == null) throw Errors.notFound("Not found");
        if (!mfa.enabled(user.id())) {
            throw Errors.forbidden("Turn on two-step sign-in to use administration");
        }
        return role;
    }

    @GetMapping("/me")
    Map<String, String> me(@AuthenticationPrincipal AuthUser user) {
        return Map.of("role", role(user));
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
            @jakarta.validation.Valid @RequestBody Decision body) {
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

    // Requests for help and abuse reports.

    record Answer(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 2000) String reply,
            boolean resolved) {}

    @GetMapping("/support")
    List<Map<String, Object>> requests(@AuthenticationPrincipal AuthUser user) {
        requireSupport(user);
        return db.sql("""
                select r.id, r.kind, r.subject, r.message, r.status, r.reply, r.created_at::text as "createdAt",
                    u.email as "from", a.name as "about", a.id as "assetId"
                from support_request r left join users u on u.id = r.user_id left join asset a on a.id = r.asset_id
                order by r.status = 'OPEN' desc, r.created_at desc limit 200""")
                .query().listOfRows();
    }

    @PostMapping("/support/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void answer(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @jakarta.validation.Valid @RequestBody Answer body) {
        requireSupport(user);
        if (db.sql("""
                update support_request set reply = ?, status = ?, handled_by_id = ?, handled_at = now() where id = ?""")
                .params(body.reply().strip(), body.resolved() ? "RESOLVED" : "OPEN", user.id(), id).update() == 0) {
            throw Errors.notFound("Request not found");
        }
        record(user, id, "admin.support_answered");
    }

    /** Takes down the public pages of an asset that was reported. */
    @PostMapping("/support/{id}/unpublish") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void unpublish(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        require(user);
        if (db.sql("""
                update qr_code set is_public = false
                where is_public and asset_id = (select asset_id from support_request where id = ?)""")
                .param(id).update() == 0) {
            throw Errors.conflict("Nothing public to take down");
        }
        record(user, id, "admin.page_unpublished");
    }

    // Workspaces, by name and size only.

    @GetMapping("/workspaces")
    List<Map<String, Object>> workspaces(@AuthenticationPrincipal AuthUser user) {
        require(user);
        return db.sql("""
                select w.id, w.name, w.type::text as type,
                    (select count(*) from workspace_member m where m.workspace_id = w.id) as members,
                    (select count(*) from asset a where a.workspace_id = w.id) as assets,
                    w.created_at::text as "createdAt"
                from workspace w order by w.created_at desc limit 200""")
                .query().listOfRows();
    }

    // Categories everyone sees.

    record CategoryName(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 80)
            String name, UUID parentId) {}

    @GetMapping("/categories")
    List<Map<String, Object>> categories(@AuthenticationPrincipal AuthUser user) {
        require(user);
        return db.sql("""
                select c.id, c.name, p.name as parent, c.parent_id as "parentId",
                    (select count(*) from asset a where a.category_id = c.id) as assets
                from asset_category c left join asset_category p on p.id = c.parent_id
                where c.workspace_id is null order by coalesce(p.name, c.name), p.name nulls first, c.name""")
                .query().listOfRows();
    }

    @PostMapping("/categories") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public void addCategory(@AuthenticationPrincipal AuthUser user,
            @jakarta.validation.Valid @RequestBody CategoryName body) {
        require(user);
        if (body.parentId() != null && db.sql("""
                select count(*) from asset_category where id = ? and workspace_id is null and parent_id is null""")
                .param(body.parentId()).query(Long.class).single() == 0) {
            throw Errors.badRequest("Unknown parent category");
        }
        var id = db.sql("insert into asset_category (parent_id, name) values (?, ?) returning id")
                .params(body.parentId(), body.name().strip()).query(UUID.class).single();
        record(user, id, "admin.category_added");
    }

    @PostMapping("/categories/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void renameCategory(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @jakarta.validation.Valid @RequestBody CategoryName body) {
        require(user);
        if (db.sql("update asset_category set name = ? where id = ? and workspace_id is null")
                .params(body.name().strip(), id).update() == 0) {
            throw Errors.notFound("Category not found");
        }
        record(user, id, "admin.category_renamed");
    }

    @DeleteMapping("/categories/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void removeCategory(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        require(user);
        if (db.sql("""
                select count(*) from asset_category where id = ? and (
                    exists (select 1 from asset a where a.category_id = asset_category.id)
                    or exists (select 1 from asset_category c where c.parent_id = asset_category.id))""")
                .param(id).query(Long.class).single() > 0) {
            throw Errors.conflict("It has assets or subcategories, so it stays");
        }
        if (db.sql("delete from asset_category where id = ? and workspace_id is null").param(id).update() == 0) {
            throw Errors.notFound("Category not found");
        }
        record(user, id, "admin.category_removed");
    }

    // Integrations: what is connected, and cutting it off. Never keys, secrets or full addresses.

    @GetMapping("/integrations")
    List<Map<String, Object>> integrations(@AuthenticationPrincipal AuthUser user) {
        require(user);
        return db.sql("""
                select k.id, 'API_KEY' as kind, w.name as workspace, k.name as detail,
                    k.last_used_at::text as "lastUsedAt", 0::bigint as failed
                from api_key k join workspace w on w.id = k.workspace_id
                where k.revoked_at is null and k.expires_at > now()
                union all
                select h.id, 'WEBHOOK', w.name, split_part(split_part(h.url, '://', 2), '/', 1),
                    (select max(d.created_at)::text from webhook_delivery d where d.webhook_id = h.id),
                    (select count(*) from webhook_delivery d where d.webhook_id = h.id and d.status = 'FAILED'
                        and d.created_at > now() - interval '7 days')
                from webhook h join workspace w on w.id = h.workspace_id
                order by failed desc, workspace limit 500""")
                .query().listOfRows();
    }

    @DeleteMapping("/integrations/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void disconnect(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        require(user);
        var done = db.sql("update api_key set revoked_at = now() where id = ? and revoked_at is null").param(id).update()
                + db.sql("delete from webhook where id = ?").param(id).update();
        if (done == 0) throw Errors.notFound("Not found");
        record(user, id, "admin.integration_disconnected");
    }

    record Delivery(boolean emailConfigured, boolean pushConfigured, long created7d, long read7d, long emailsWaiting,
            String oldestWaiting, long pushesSent7d, long devices, long webhooksPending, long webhooksFailed7d) {}

    @GetMapping("/notifications")
    Delivery notifications(@AuthenticationPrincipal AuthUser user) {
        require(user);
        return db.sql("""
                select :email::boolean as email_configured, :push::boolean as push_configured,
                    count(*) filter (where created_at > now() - interval '7 days') as created7d,
                    count(*) filter (where created_at > now() - interval '7 days' and read_at is not null) as read7d,
                    count(*) filter (where email_pending) as emails_waiting,
                    (min(created_at) filter (where email_pending))::text as oldest_waiting,
                    count(*) filter (where pushed_at > now() - interval '7 days') as pushes_sent7d,
                    (select count(*) from device_token) as devices,
                    (select count(*) from webhook_delivery where status = 'PENDING') as webhooks_pending,
                    (select count(*) from webhook_delivery where status = 'FAILED'
                        and created_at > now() - interval '7 days') as webhooks_failed7d
                from notification""")
                .param("email", emailOn).param("push", pushOn).query(Delivery.class).single();
    }

    /** Totals only. */
    @GetMapping("/usage")
    Map<String, Object> usage(@AuthenticationPrincipal AuthUser user) {
        require(user);
        usage.flush();
        var result = new java.util.LinkedHashMap<String, Object>();
        result.put("activation", db.sql("""
                select (select count(*) from users) as "registeredUsers",
                    (select count(distinct actor_id) from asset_event where type = 'asset.registered') as "addedAnAsset",
                    (select count(distinct uploaded_by_id) from document_version) as "uploadedADocument",
                    (select count(distinct actor_id) from asset_event where type like 'maintenance.%') as "recordedMaintenance" """)
                .query().singleRow());
        result.put("engagement", db.sql("""
                select (select count(distinct user_id) from session where last_used_at > now() - interval '30 days')
                        as "monthlyActiveUsers",
                    (select round(count(*)::numeric / greatest((select count(*) from workspace), 1), 1) from asset)
                        as "assetsPerWorkspace",
                    (select count(*) from notification where read_at > now() - interval '30 days') as "remindersRead30d",
                    (select count(*) from asset_event where type = 'maintenance.completed'
                        and created_at > now() - interval '30 days') as "maintenanceCompleted30d" """)
                .query().singleRow());
        result.put("business", db.sql("""
                with business as (select id from workspace where type = 'BUSINESS')
                select (select count(distinct e.workspace_id) from asset_event e join business b on b.id = e.workspace_id
                        where e.created_at > now() - interval '30 days') as "activeBusinessWorkspaces",
                    (select round(count(*)::numeric / greatest((select count(*) from business), 1), 1)
                        from asset a join business b on b.id = a.workspace_id) as "assetsPerBusiness",
                    (select count(*) from workspace_member m join business b on b.id = m.workspace_id
                        where not m.suspended) as "businessMembers",
                    (select count(*) from asset_audit where completed_at is not null) as "completedAudits",
                    (select count(*) from repair) as "serviceRecords" """)
                .query().singleRow());
        result.put("last30Days", db.sql("""
                select name, sum(total) as total from usage_count where day > current_date - 30
                group by name order by name""")
                .query().listOfRows());
        return result;
    }

    private void change(UUID id, String sql) {
        if (db.sql(sql).param(id).update() == 0) throw Errors.conflict("The account is not in a state for that");
    }

    private void record(AuthUser admin, UUID target, String action) {
        audit.save(AuditLog.of(action, admin.id()).target(target));
    }
}
