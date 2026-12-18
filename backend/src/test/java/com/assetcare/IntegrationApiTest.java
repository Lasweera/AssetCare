package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@TestPropertySource(properties = {"app.webhooks-allow-local=true", "app.webhook-poll-ms=200"})
class IntegrationApiTest extends ApiTestSupport {
    private Tokens owner;
    private String ws;
    private String base;

    @BeforeEach
    void setUp() {
        owner = signUp("owner@example.com");
        ws = call("GET", "/workspaces", owner.access(), null).body().get(0).get("id").asString();
        base = "/workspaces/" + ws;
    }

    private JsonNode get(String token, String path) {
        var reply = call("GET", path, token, null);
        assertThat(reply.status()).as(path + " " + reply.raw()).isEqualTo(200);
        return reply.body();
    }

    private JsonNode post(String token, String path, Object body, int expected, String... headers) {
        var reply = call("POST", path, token, body, headers);
        assertThat(reply.status()).as(path + " " + reply.raw()).isEqualTo(expected);
        return reply.body();
    }

    @Test
    void replayingAQueuedChangeDoesItOnce() {
        var body = Map.of("name", "Drill");
        String[] key = {"Idempotency-Key", "device1-op-0001"};
        var first = post(owner.access(), base + "/assets", body, 201, key);
        var again = call("POST", base + "/assets", owner.access(), body, key);
        assertThat(again.status()).isEqualTo(201);
        assertThat(again.body()).isEqualTo(first);
        assertThat(get(owner.access(), base + "/assets").get("items")).hasSize(1);
        post(owner.access(), base + "/assets", Map.of("name", "Saw"), 422, key);
        // A failure is not remembered, so the corrected request may use the same key.
        post(owner.access(), base + "/assets", Map.of("name", ""), 400, "Idempotency-Key", "device1-op-0002");
        post(owner.access(), base + "/assets", body, 201, "Idempotency-Key", "device1-op-0002");
    }

    @Test
    void changeFeedListsWhatChangedAndWhatLeft() {
        var asset = post(owner.access(), base + "/assets", Map.of("name", "Drill"), 201)
                .get("asset").get("id").asString();
        var first = get(owner.access(), base + "/sync/changes");
        assertThat(first.get("assets").get(0).get("assetId").asString()).isEqualTo(asset);
        var cursor = first.get("cursor").asLong();
        assertThat(get(owner.access(), base + "/sync/changes?since=" + cursor).get("assets")).isEmpty();

        var repair = post(owner.access(), base + "/assets/" + asset + "/repairs", Map.of("issue", "Smoke"), 201);
        var next = get(owner.access(), base + "/sync/changes?since=" + cursor);
        assertThat(next.get("assets").get(0).get("changed").toString()).contains("repairs");
        var stale = Map.of("issue", "Smoke", "version", repair.get("version").asInt() + 5);
        assertThat(call("PUT", base + "/assets/" + asset + "/repairs/" + repair.get("id").asString(),
                owner.access(), stale).status()).isEqualTo(409);

        var buyer = signUp("buyer@example.com");
        var other = get(buyer.access(), "/workspaces").get(0).get("id").asString();
        var transfer = post(owner.access(), base + "/assets/" + asset + "/transfers",
                Map.of("recipientEmail", "buyer@example.com"), 201).get("id").asString();
        post(buyer.access(), "/transfers/" + transfer + "/accept", Map.of("workspaceId", other), 200);
        var after = get(owner.access(), base + "/sync/changes?since=" + cursor);
        assertThat(after.get("removed").get(0).asString()).isEqualTo(asset);
        assertThat(after.get("assets")).isEmpty();
    }

    @Test
    void changeFeedIsPaged() {
        jdbc.sql("""
                insert into asset (workspace_id, name, created_by_id, public_code)
                select cast(? as uuid), 'A' || i, (select id from users), 'P' || i from generate_series(1, 501) i""")
                .param(ws).update();
        var first = get(owner.access(), base + "/sync/changes");
        assertThat(first.get("assets")).hasSize(500);
        var rest = get(owner.access(), base + "/sync/changes?after=" + first.get("next").asString());
        assertThat(rest.get("assets")).hasSize(1);
        assertThat(rest.get("next").isNull()).isTrue();
    }

    @Test
    void apiKeysStayInsideTheirScope() {
        var read = post(owner.access(), base + "/api-keys", Map.of("name", "reader"), 201);
        var write = post(owner.access(), base + "/api-keys", Map.of("name", "writer", "canWrite", true), 201);
        var reader = read.get("key").asString();
        var writer = write.get("key").asString();
        get(reader, base + "/assets");
        post(reader, base + "/assets", Map.of("name", "No"), 401);
        var asset = post(writer, base + "/assets", Map.of("name", "Yes"), 201).get("asset").get("id").asString();
        post(writer, base + "/assets/" + asset + "/transfers", Map.of("recipientEmail", "x@example.com"), 401);
        post(writer, base + "/api-keys", Map.of("name", "more"), 401);
        assertThat(call("GET", base + "/employees", writer, null).status()).isEqualTo(401);
        assertThat(call("GET", "/users/me", writer, null).status()).isEqualTo(401);
        assertThat(call("GET", "/workspaces/" + asset + "/assets", writer, null).status()).isEqualTo(401);

        assertThat(call("DELETE", base + "/api-keys/" + read.get("id").asString(), owner.access(), null).status())
                .isEqualTo(204);
        assertThat(call("GET", base + "/assets", reader, null).status()).isEqualTo(401);
    }

    @Test
    void deliversSignedWebhooksWithIdentifiersOnly() throws Exception {
        var received = new LinkedBlockingQueue<String[]>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", exchange -> {
            var headers = exchange.getRequestHeaders();
            received.add(new String[] {new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
                    headers.getFirst("X-AssetCare-Timestamp"), headers.getFirst("X-AssetCare-Signature")});
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        try {
            var hook = post(owner.access(), base + "/webhooks", Map.of(
                    "url", "http://127.0.0.1:" + server.getAddress().getPort() + "/hook",
                    "topics", List.of("asset")), 201);
            post(owner.access(), base + "/assets", Map.of("name", "Secret name"), 201);
            var call = received.poll(10, TimeUnit.SECONDS);
            assertThat(call).isNotNull();
            assertThat(call[0]).contains("asset.registered").doesNotContain("Secret name");
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hook.get("secret").asString().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            assertThat(call[2]).isEqualTo("sha256=" + HexFormat.of().formatHex(
                    mac.doFinal((call[1] + "." + call[0]).getBytes(StandardCharsets.UTF_8))));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void customerChecksAndAcceptsARetailersDetails() {
        var customer = signUp("customer@example.com");
        var mine = get(customer.access(), "/workspaces").get(0).get("id").asString();
        var id = post(owner.access(), base + "/handovers", Map.of("recipientEmail", "customer@example.com",
                "name", "Television", "price", 90000, "currency", "LKR", "warrantyMonths", 24), 201)
                .get("id").asString();
        post(owner.access(), "/handovers/" + id + "/accept", Map.of("workspaceId", ws), 404);
        assertThat(get(customer.access(), "/handovers")).hasSize(1);
        var asset = post(customer.access(), "/handovers/" + id + "/accept", Map.of("workspaceId", mine), 200)
                .get("assetId").asString();
        var path = "/workspaces/" + mine + "/assets/" + asset;
        assertThat(get(customer.access(), path + "/purchases")).hasSize(1);
        assertThat(get(customer.access(), path + "/warranties")).hasSize(1);
        post(customer.access(), "/handovers/" + id + "/accept", Map.of("workspaceId", mine), 404);
    }
}
