package com.assetcare.integration;

import com.assetcare.asset.AssetEventRecorded;
import com.assetcare.common.SecretCipher;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Queues a delivery in the same transaction as the change, then sends it from the queue.
 * The payload carries identifiers only: the receiver reads details through the API with a key.
 */
@Component
class WebhookSender {
    private static final int MAX_ATTEMPTS = 6;

    private record Due(UUID id, String url, String secret, String eventType, String payload, int attempts) {}

    private final JdbcClient db;
    private final boolean allowLocal;
    private final SecretCipher cipher;
    // Redirects are not followed, so a public address cannot bounce a delivery to a private one.
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    WebhookSender(JdbcClient db, SecretCipher cipher, @Value("${app.webhooks-allow-local:false}") boolean allowLocal) {
        this.db = db;
        this.cipher = cipher;
        this.allowLocal = allowLocal;
    }

    @EventListener
    void queue(AssetEventRecorded event) {
        var topic = event.type().substring(0, event.type().indexOf('.'));
        // All values are ids, fixed words or a timestamp, so none needs escaping.
        var payload = "{\"event\":\"%s\",\"eventId\":\"%s\",\"assetId\":\"%s\",\"workspaceId\":\"%s\",\"occurredAt\":\"%s\"}"
                .formatted(event.type(), event.eventId(), event.assetId(), event.workspaceId(), event.occurredAt());
        db.sql("""
                insert into webhook_delivery (webhook_id, event_type, payload)
                select id, ?, ? from webhook where workspace_id = ? and ? = any(topics)""")
                .params(event.type(), payload, event.workspaceId(), topic).update();
    }

    @Scheduled(fixedDelayString = "${app.webhook-poll-ms:10000}")
    void send() {
        // Claiming pushes the next attempt forward, so two servers never send the same row at once.
        List<Due> due = db.sql("""
                update webhook_delivery d set attempts = d.attempts + 1, next_attempt_at = now() + interval '5 minutes'
                from webhook w
                where w.id = d.webhook_id and d.id in (select id from webhook_delivery
                    where status = 'PENDING' and next_attempt_at <= now()
                    order by next_attempt_at limit 20 for update skip locked)
                returning d.id, w.url, w.secret, d.event_type, d.payload, d.attempts""")
                .query(Due.class).list();
        due.forEach(this::deliver);
    }

    private void deliver(Due due) {
        var status = post(due);
        var delivered = status != null && status / 100 == 2;
        var outcome = delivered ? "DELIVERED" : due.attempts() >= MAX_ATTEMPTS ? "FAILED" : "PENDING";
        // Waits 1, 4, 16, 64 and 256 minutes between attempts.
        db.sql("""
                update webhook_delivery set status = ?, response_status = ?,
                    next_attempt_at = now() + make_interval(mins => ?) where id = ?""")
                .params(outcome, status, 1 << (2 * (due.attempts() - 1)), due.id()).update();
    }

    private Integer post(Due due) {
        if (!allowed(due.url())) return null;
        var timestamp = String.valueOf(Instant.now().getEpochSecond());
        var request = HttpRequest.newBuilder(URI.create(due.url()))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("User-Agent", "AssetCare-Webhooks")
                .header("X-AssetCare-Event", due.eventType())
                .header("X-AssetCare-Delivery", due.id().toString())
                .header("X-AssetCare-Timestamp", timestamp)
                .header("X-AssetCare-Signature", "sha256=" + sign(cipher.decrypt(due.secret()), timestamp + "." + due.payload()))
                .POST(HttpRequest.BodyPublishers.ofString(due.payload()))
                .build();
        try {
            return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /**
     * https to a public address only, so a webhook cannot be aimed at this server's own network.
     * ponytail: the name is resolved again when connecting; block private egress at the network too.
     */
    boolean allowed(String url) {
        try {
            var uri = URI.create(url);
            if (uri.getHost() == null || uri.getUserInfo() != null) return false;
            if (allowLocal) return true;
            if (!"https".equals(uri.getScheme())) return false;
            for (var address : InetAddress.getAllByName(uri.getHost())) {
                var first = address.getAddress()[0] & 0xff;
                var second = address.getAddress()[1] & 0xff;
                var ipv4 = address.getAddress().length == 4;
                if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                        || address.isSiteLocalAddress() || address.isMulticastAddress()
                        || ipv4 && (first == 0 || first >= 224 || first == 100 && second >= 64 && second < 128)
                        || !ipv4 && (first & 0xfe) == 0xfc) {
                    return false;
                }
            }
            return true;
        } catch (IllegalArgumentException | IOException e) {
            return false;
        }
    }

    static String sign(String secret, String content) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
