package com.assetcare.notification;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Sends notifications to phones through Firebase Cloud Messaging. Off unless app.fcm.credentials
 * names a service account file.
 */
@Component
class Pusher {
    private static final Logger log = LoggerFactory.getLogger(Pusher.class);

    private record Account(String projectId, String email, PrivateKey key, String tokenUri) {}

    private record Pending(UUID id, UUID userId, UUID workspaceId, UUID assetId, String title, String body,
            String timeZone, Integer quietFrom, Integer quietTo) {}

    private final JdbcClient db;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Account account;
    private final String endpoint;
    private String accessToken;
    private Instant expires = Instant.MIN;

    Pusher(JdbcClient db, @Value("${app.fcm.credentials:}") String credentials,
            @Value("${app.fcm.endpoint:https://fcm.googleapis.com}") String endpoint) {
        this.db = db;
        this.endpoint = endpoint;
        this.account = credentials.isBlank() ? null : read(Path.of(credentials.strip()));
    }

    private Account read(Path file) {
        try {
            var node = json.readTree(Files.readString(file));
            var pem = node.get("private_key").asString().replaceAll("-----[A-Z ]+-----|\\s", "");
            var key = KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
            return new Account(node.get("project_id").asString(), node.get("client_email").asString(), key,
                    node.get("token_uri").asString());
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Could not read the Firebase service account file", e);
        }
    }

    @Scheduled(fixedDelayString = "${app.notification-push-ms:60000}")
    void push() {
        if (account == null) return;
        var pending = db.sql("""
                select n.id, n.user_id, n.workspace_id, n.asset_id, n.title, n.body, u.time_zone, s.quiet_from, s.quiet_to
                from notification n join users u on u.id = n.user_id and u.status = 'ACTIVE'
                    left join notification_setting s on s.user_id = n.user_id
                where n.pushed_at is null and n.in_app and n.created_at > now() - interval '2 days'
                    and exists (select 1 from device_token d where d.user_id = n.user_id)
                    and not exists (select 1 from notification_preference p where p.user_id = n.user_id
                        and p.category = n.category and not p.push)
                    and (select c.granted from user_consent c where c.user_id = n.user_id
                        and c.purpose = 'PUSH_NOTIFICATIONS' order by c.id desc limit 1)
                    and exists (select 1 from workspace_member m where m.workspace_id = n.workspace_id
                        and m.user_id = n.user_id and not m.suspended)
                order by n.created_at limit 200""").query(Pending.class).list();
        for (var message : pending) {
            if (quiet(message)) continue;
            // Claimed first, so it is never sent twice.
            if (db.sql("update notification set pushed_at = now() where id = ? and pushed_at is null")
                    .param(message.id()).update() != 1) continue;
            var tokens = db.sql("""
                    select d.token from device_token d join session s on s.id = d.session_id
                    where d.user_id = ? and s.revoked_at is null and s.expires_at > now()""")
                    .param(message.userId()).query(String.class).list();
            tokens.forEach(token -> send(token, message));
        }
    }

    private static boolean quiet(Pending message) {
        if (message.quietFrom() == null || message.quietTo() == null) return false;
        var hour = Instant.now().atZone(ZoneId.of(message.timeZone())).getHour();
        return Notifier.quietAt(hour, message.quietFrom(), message.quietTo());
    }

    private void send(String token, Pending message) {
        var data = new java.util.HashMap<String, String>();
        data.put("workspaceId", message.workspaceId().toString());
        if (message.assetId() != null) data.put("assetId", message.assetId().toString());
        var body = Map.of("message", Map.of("token", token, "data", data,
                "notification", Map.of("title", message.title(), "body", message.body() == null ? "" : message.body())));
        try {
            var response = http.send(HttpRequest.newBuilder(
                            URI.create(endpoint + "/v1/projects/" + account.projectId() + "/messages:send"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + accessToken())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                    .build(), HttpResponse.BodyHandlers.ofString());
            // The app was removed or the token replaced.
            if (response.statusCode() == 404) {
                db.sql("delete from device_token where token = ?").param(token).update();
            } else if (response.statusCode() != 200) {
                log.warn("Push refused with status {}", response.statusCode());
            }
        } catch (IOException e) {
            log.warn("Push failed: {}", e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Google's service account flow: a signed claim exchanged for a short-lived token. */
    private synchronized String accessToken() throws IOException, InterruptedException {
        var now = Instant.now();
        if (now.isBefore(expires)) return accessToken;
        try {
            var claims = new JWTClaimsSet.Builder()
                    .issuer(account.email())
                    .audience(account.tokenUri())
                    .claim("scope", "https://www.googleapis.com/auth/firebase.messaging")
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plusSeconds(3600)))
                    .build();
            var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
            jwt.sign(new RSASSASigner(account.key()));
            var form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", StandardCharsets.UTF_8)
                    + "&assertion=" + jwt.serialize();
            var response = http.send(HttpRequest.newBuilder(URI.create(account.tokenUri()))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IOException("Token request failed: " + response.statusCode());
            var reply = json.readTree(response.body());
            accessToken = reply.get("access_token").asString();
            expires = now.plusSeconds(reply.get("expires_in").asInt() - 60);
            return accessToken;
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
