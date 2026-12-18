package com.assetcare.integration;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.SecretCipher;
import com.assetcare.common.Text;
import com.assetcare.common.Tokens;
import com.assetcare.security.ApiKeyAuthentication;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API keys and webhooks. Owners and admins only. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class IntegrationController {
    static final Set<String> TOPICS = Set.of("asset", "purchase", "warranty", "claim", "document", "maintenance",
            "repair", "inspection", "component", "assignment", "movement", "ownership");

    record KeyRequest(@NotBlank @Size(max = 80) String name, Boolean canWrite,
            @Min(1) @Max(365) Integer expiresInDays) {
        KeyRequest {
            name = Text.clean(name);
            expiresInDays = expiresInDays == null ? 90 : expiresInDays;
            canWrite = canWrite != null && canWrite;
        }
    }

    record KeyView(UUID id, String name, boolean canWrite, OffsetDateTime expiresAt, OffsetDateTime revokedAt,
            OffsetDateTime lastUsedAt) {}

    /** key is shown this once and cannot be read again. */
    record NewKey(UUID id, String key, List<String> scopes) {}

    record HookRequest(@NotBlank @Size(max = 500) String url, @NotEmpty Set<@NotNull String> topics) {}

    record Hook(UUID id, String url, String topics) {}

    record NewHook(UUID id, String secret) {}

    record Delivery(UUID id, String eventType, String status, int attempts, Integer responseStatus,
            OffsetDateTime createdAt) {}

    private final JdbcClient db;
    private final AccessService access;
    private final WebhookSender sender;
    private final AuditLogRepository audit;
    private final SecretCipher cipher;

    IntegrationController(JdbcClient db, AccessService access, WebhookSender sender, AuditLogRepository audit,
            SecretCipher cipher) {
        this.db = db;
        this.access = access;
        this.sender = sender;
        this.audit = audit;
        this.cipher = cipher;
    }

    @GetMapping("/api-keys")
    List<KeyView> keys(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        admin(user, workspaceId);
        return db.sql("""
                select id, name, can_write, expires_at, revoked_at, last_used_at from api_key
                where workspace_id = ? order by created_at""")
                .param(workspaceId).query(KeyView.class).list();
    }

    @PostMapping("/api-keys") @ResponseStatus(HttpStatus.CREATED)
    NewKey createKey(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody KeyRequest body) {
        admin(user, workspaceId);
        var key = ApiKeyAuthentication.PREFIX + Tokens.random();
        var id = db.sql("""
                insert into api_key (workspace_id, created_by_id, name, key_hash, can_write, expires_at)
                values (?, ?, ?, ?, ?, ?) returning id""")
                .params(workspaceId, user.id(), body.name(), Tokens.hash(key), body.canWrite(),
                        OffsetDateTime.now(ZoneOffset.UTC).plusDays(body.expiresInDays()))
                .query(UUID.class).single();
        audit.save(AuditLog.of("api_key.created", user.id()).workspace(workspaceId).target(id));
        return new NewKey(id, key, ApiKeys.scopes(body.canWrite()));
    }

    @DeleteMapping("/api-keys/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeKey(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId, @PathVariable UUID id) {
        admin(user, workspaceId);
        if (db.sql("update api_key set revoked_at = now() where id = ? and workspace_id = ? and revoked_at is null")
                .params(id, workspaceId).update() == 0) {
            throw Errors.notFound("Key not found");
        }
        audit.save(AuditLog.of("api_key.revoked", user.id()).workspace(workspaceId).target(id));
    }

    @GetMapping("/webhooks")
    List<Hook> hooks(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        admin(user, workspaceId);
        return db.sql("""
                select id, url, array_to_string(topics, ',') as topics from webhook
                where workspace_id = ? order by created_at""")
                .param(workspaceId).query(Hook.class).list();
    }

    @PostMapping("/webhooks") @ResponseStatus(HttpStatus.CREATED)
    NewHook createHook(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody HookRequest body) {
        admin(user, workspaceId);
        if (!TOPICS.containsAll(body.topics())) throw Errors.badRequest("Topics are " + TOPICS);
        if (!sender.allowed(body.url())) throw Errors.badRequest("Use an https address on the public internet");
        var secret = Tokens.random();
        var id = db.sql("""
                insert into webhook (workspace_id, url, secret, topics)
                values (?, ?, ?, string_to_array(?, ',')) returning id""")
                .params(workspaceId, body.url(), cipher.encrypt(secret), String.join(",", body.topics()))
                .query(UUID.class).single();
        audit.save(AuditLog.of("webhook.created", user.id()).workspace(workspaceId).target(id));
        return new NewHook(id, secret);
    }

    @DeleteMapping("/webhooks/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeHook(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId, @PathVariable UUID id) {
        admin(user, workspaceId);
        if (db.sql("delete from webhook where id = ? and workspace_id = ?").params(id, workspaceId).update() == 0) {
            throw Errors.notFound("Webhook not found");
        }
        audit.save(AuditLog.of("webhook.removed", user.id()).workspace(workspaceId).target(id));
    }

    @GetMapping("/webhooks/{id}/deliveries")
    List<Delivery> deliveries(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID id) {
        admin(user, workspaceId);
        return db.sql("""
                select d.id, d.event_type, d.status, d.attempts, d.response_status, d.created_at
                from webhook_delivery d join webhook w on w.id = d.webhook_id
                where w.id = ? and w.workspace_id = ? order by d.created_at desc limit 100""")
                .params(id, workspaceId).query(Delivery.class).list();
    }

    private void admin(AuthUser user, UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.UPDATE_WORKSPACE);
    }
}
