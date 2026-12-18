package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPairGenerator;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Push against a stand-in for Google's token and messaging endpoints. */
class PushApiTest extends ApiTestSupport {
    private static final List<String> sent = new CopyOnWriteArrayList<>();
    private static final HttpServer google = start();

    private static HttpServer start() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                var token = exchange.getRequestURI().getPath().equals("/token");
                if (!token) sent.add(exchange.getRequestHeaders().getFirst("Authorization") + " " + body);
                var reply = (token ? "{\"access_token\":\"test-access\",\"expires_in\":3600}" : "{}").getBytes();
                exchange.sendResponseHeaders(200, reply.length);
                exchange.getResponseBody().write(reply);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void firebase(DynamicPropertyRegistry properties) throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var pem = "-----BEGIN PRIVATE KEY-----\\n"
                + Base64.getEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                + "\\n-----END PRIVATE KEY-----\\n";
        var base = "http://127.0.0.1:" + google.getAddress().getPort();
        var file = Files.createTempFile("firebase", ".json");
        file.toFile().deleteOnExit();
        Files.writeString(file, "{\"project_id\":\"test\",\"client_email\":\"push@test\",\"private_key\":\"" + pem
                + "\",\"token_uri\":\"" + base + "/token\"}");
        properties.add("app.fcm.credentials", file::toString);
        properties.add("app.fcm.endpoint", () -> base);
        properties.add("app.notification-push-ms", () -> "200");
    }

    @AfterAll
    static void stop() {
        google.stop(0);
    }

    @Test
    void aReminderReachesASignedInPhoneOnce() throws Exception {
        var owner = signUp("push@example.test").access();
        var workspace = call("GET", "/workspaces", owner, null).body().get(0).get("id").asString();
        var base = "/workspaces/" + workspace + "/assets";
        var asset = call("POST", base, owner, Map.of("name", "Fridge")).body().get("asset").get("id").asString();
        // Nothing goes through Google until the person agrees.
        assertThat(call("PUT", "/users/me/consents/PUSH_NOTIFICATIONS", owner, Map.of("granted", true)).status())
                .isEqualTo(204);
        assertThat(call("PUT", "/devices", owner, Map.of("token", "phone-1")).status()).isEqualTo(204);
        call("POST", base + "/" + asset + "/warranties", owner,
                Map.of("name", "Maker", "type", "MANUFACTURER", "endsOn", LocalDate.now().plusDays(5).toString()));
        call("POST", "/notifications/refresh", owner, null);

        for (var i = 0; i < 50 && sent.isEmpty(); i++) Thread.sleep(100);
        Thread.sleep(600);
        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst()).startsWith("Bearer test-access ").contains("phone-1", "Fridge", asset);
    }
}
