package com.assetcare.integration;

import com.assetcare.common.Tokens;
import com.assetcare.security.ApiKeyAuthentication;
import com.assetcare.security.AuthUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * A key acts as the person who made it, inside one workspace and only on the routes listed here,
 * so it stops working if they lose access. It can never manage people, keys, webhooks or ownership.
 */
@Component
class ApiKeys implements ApiKeyAuthentication {
    private static final Pattern READS = Pattern.compile(
            "(assets|maintenance|repairs|dashboard|reports|analytics|sync|locations|departments|handovers)(/.*)?");
    private static final Pattern WRITES = Pattern.compile(
            "assets(/[0-9a-fA-F-]{36}(/(purchases|warranties|documents|maintenance-plans|maintenance-records|"
                    + "maintenance-readings|repairs|inspections|components|costs)(/.*)?)?)?|assets/import|handovers(/.*)?");
    /** Sharing, hand-offs and sign-off on a provider's work stay with people. */
    private static final Pattern NEVER = Pattern.compile(".*/(invitations|transfers|qr-codes|approval|review)(/.*)?");

    private record Key(UUID id, UUID workspaceId, UUID userId, String email, boolean canWrite) {}

    private final JdbcClient db;

    ApiKeys(JdbcClient db) {
        this.db = db;
    }

    @Override
    public Optional<AuthUser> authenticate(String token, String method, String path) {
        var key = db.sql("""
                select k.id, k.workspace_id, u.id as user_id, u.email, k.can_write
                from api_key k join users u on u.id = k.created_by_id
                where k.key_hash = ? and k.revoked_at is null and k.expires_at > now() and u.status = 'ACTIVE'""")
                .param(Tokens.hash(token)).query(Key.class).optional().orElse(null);
        if (key == null || !allowed(key, method, path)) return Optional.empty();
        db.sql("update api_key set last_used_at = now() where id = ?").param(key.id()).update();
        return Optional.of(new AuthUser(key.userId(), key.email(), null));
    }

    private static boolean allowed(Key key, String method, String path) {
        var prefix = "/api/v1/workspaces/" + key.workspaceId() + "/";
        if (!path.startsWith(prefix) || path.contains("..") || path.contains(";") || path.contains("%")) return false;
        var rest = path.substring(prefix.length());
        if (NEVER.matcher(rest).matches()) return false;
        if (method.equals("GET")) return READS.matcher(rest).matches();
        return key.canWrite() && (method.equals("POST") || method.equals("PUT")) && WRITES.matcher(rest).matches();
    }

    static List<String> scopes(boolean canWrite) {
        return canWrite ? List.of("read", "write") : List.of("read");
    }
}
