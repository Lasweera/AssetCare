package com.assetcare.sync;

import com.assetcare.common.Tokens;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * A change sent with an Idempotency-Key happens once: sending it again returns the first answer.
 * This is what lets a device replay its queue of offline changes. Only successes are remembered,
 * because a failed request changed nothing and may be tried again.
 */
@Component
class IdempotencyFilter extends OncePerRequestFilter {
    private static final Pattern WORKSPACE = Pattern.compile("^/api/v1/workspaces/([0-9a-fA-F-]{36})/.+");
    private static final int MAX_BODY = 1024 * 1024;

    private record Stored(String requestHash, Integer status, String contentType, byte[] body) {}

    private final JdbcClient db;
    private final AccessService access;

    IdempotencyFilter(JdbcClient db, AccessService access) {
        this.db = db;
        this.access = access;
    }

    /** Long enough for a device that was offline for a month to replay safely. */
    @Scheduled(cron = "0 17 3 * * *")
    void forgetOld() {
        db.sql("delete from idempotency_key where created_at < now() - interval '30 days'").update();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var key = request.getHeader("Idempotency-Key");
        var path = WORKSPACE.matcher(request.getRequestURI());
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (key == null || request.getMethod().equals("GET") || !path.matches() || authentication == null
                || !(authentication.getPrincipal() instanceof AuthUser user)) {
            chain.doFilter(request, response);
            return;
        }
        if (key.length() < 8 || key.length() > 100) {
            response.sendError(400, "Idempotency-Key must be 8 to 100 characters");
            return;
        }

        var target = request.getMethod() + " " + request.getRequestURI() + "?" + request.getQueryString();
        var forward = request;
        // A file upload's encoding differs between attempts, so only its target is compared.
        var type = request.getContentType();
        if (type == null || !type.startsWith("multipart/")) {
            var body = request.getInputStream().readNBytes(MAX_BODY + 1);
            if (body.length > MAX_BODY) {
                response.sendError(413);
                return;
            }
            target += "\n" + new String(body, StandardCharsets.UTF_8);
            forward = replayable(request, body);
        }
        var hash = Tokens.hash(target);

        var claimed = db.sql("""
                insert into idempotency_key (user_id, key, request_hash) values (?, ?, ?)
                on conflict do nothing""")
                .params(user.id(), key, hash).update() == 1;
        if (!claimed) {
            replay(response, user.id(), key, hash, UUID.fromString(path.group(1)));
            return;
        }

        var captured = new ContentCachingResponseWrapper(response);
        var succeeded = false;
        try {
            chain.doFilter(forward, captured);
            succeeded = captured.getStatus() / 100 == 2;
        } finally {
            if (succeeded) {
                db.sql("update idempotency_key set status = ?, content_type = ?, body = ? where user_id = ? and key = ?")
                        .params(captured.getStatus(), captured.getContentType(), captured.getContentAsByteArray(),
                                user.id(), key)
                        .update();
            } else {
                db.sql("delete from idempotency_key where user_id = ? and key = ?").params(user.id(), key).update();
            }
            captured.copyBodyToResponse();
        }
    }

    private void replay(HttpServletResponse response, UUID userId, String key, String hash, UUID workspaceId)
            throws IOException {
        var stored = db.sql("""
                select request_hash, status, content_type, body from idempotency_key
                where user_id = ? and key = ?""")
                .params(userId, key).query(Stored.class).optional().orElse(null);
        if (stored == null || stored.status() == null) {
            response.sendError(409, "This operation is still being processed");
        } else if (!stored.requestHash().equals(hash)) {
            response.sendError(422, "This Idempotency-Key was used for a different request");
        } else {
            try {
                // Someone removed from the workspace since must not get the old answer.
                access.require(userId, workspaceId);
            } catch (RuntimeException e) {
                response.sendError(404);
                return;
            }
            response.setStatus(stored.status());
            response.setHeader("Idempotency-Replayed", "true");
            if (stored.contentType() != null) response.setContentType(stored.contentType());
            response.getOutputStream().write(stored.body());
        }
    }

    private static HttpServletRequest replayable(HttpServletRequest request, byte[] body) {
        var source = new ByteArrayInputStream(body);
        var stream = new ServletInputStream() {
            @Override public int read() { return source.read(); }
            @Override public int read(byte[] target, int offset, int length) { return source.read(target, offset, length); }
            @Override public boolean isFinished() { return source.available() == 0; }
            @Override public boolean isReady() { return true; }
            @Override public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
        };
        return new HttpServletRequestWrapper(request) {
            @Override public ServletInputStream getInputStream() { return stream; }
            @Override public BufferedReader getReader() {
                return new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
        };
    }
}
