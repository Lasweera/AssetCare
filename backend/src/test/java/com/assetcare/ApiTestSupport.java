package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import java.nio.ByteBuffer;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Runs the real server against the assetcare_test database, which the tests wipe. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.import=",
        "spring.datasource.url=${TEST_DB_URL:jdbc:postgresql://localhost:5433/assetcare_test}",
        "spring.datasource.password=${TEST_DB_PASSWORD:assetcare_dev}",
        "app.jwt-secret=test-only-secret-test-only-secret-1234",
        "app.data-key=test-only-data-key-test-only-data-key-12",
        "app.cookie-secure=true",
        "app.admin-emails=admin@example.test",
        "app.support-emails=support@example.test",
        "app.storage-dir=target/test-uploads",
        "app.rate-limit=100000",
        "app.auth-rate-limit=100000"
})
abstract class ApiTestSupport {
    static final String PASSWORD = "correct-horse-battery";

    private final HttpClient http = HttpClient.newHttpClient();
    final ObjectMapper json = new ObjectMapper();

    @LocalServerPort int port;
    @MockitoBean JavaMailSender mail;
    @Autowired JdbcClient jdbc;

    /** Keeps the seeded categories. audit_log is append-only by design and is left alone. */
    @BeforeEach
    void wipe() {
        jdbc.sql("TRUNCATE users, asset CASCADE").update();
        jdbc.sql("DELETE FROM workspace").update();
    }

    HttpResponse<byte[]> send(HttpRequest.Builder request, String path, String token) {
        try {
            request.uri(URI.create("http://localhost:" + port + "/api/v1" + path));
            if (token != null) request.header("Authorization", "Bearer " + token);
            return http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    Reply upload(String path, String token, String fileName, byte[] content, Map<String, String> fields) {
        var boundary = "test-boundary";
        var body = new ByteArrayOutputStream();
        fields.forEach((name, value) -> body.writeBytes(("--" + boundary
                + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n").getBytes()));
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + fileName
                + "\"\r\nContent-Type: application/pdf\r\n\r\n").getBytes());
        body.writeBytes(content);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes());
        var response = send(HttpRequest.newBuilder()
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())), path, token);
        return new Reply(response.statusCode(), response.body().length == 0 ? null : json.readTree(response.body()), null);
    }


    record Reply(int status, JsonNode body, HttpResponse<String> raw) {}

    record Tokens(String access, String refresh) {}

    Reply call(String method, String path, String token, Object body, String... headers) {
        try {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                    .method(method, body == null
                            ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            if (body != null) request.header("Content-Type", "application/json");
            if (token != null) request.header("Authorization", "Bearer " + token);
            if (headers.length > 0) request.headers(headers);
            var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            var text = response.body();
            return new Reply(response.statusCode(), text.isBlank() ? null : json.readTree(text), response);
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    String mailedToken(String to) {
        var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, atLeastOnce()).send(sent.capture());
        var text = sent.getAllValues().reversed().stream()
                .filter(m -> m.getTo()[0].equals(to))
                .findFirst().orElseThrow().getText();
        var match = Pattern.compile("#token=([\\w-]+)").matcher(text);
        assertThat(match.find()).isTrue();
        return match.group(1);
    }

    void register(String email) {
        var reply = call("POST", "/auth/register", null,
                Map.of("email", email, "password", PASSWORD, "displayName", email));
        assertThat(reply.status()).isEqualTo(202);
    }

    Tokens signIn(String email, String password) {
        var reply = call("POST", "/auth/login", null, Map.of("email", email, "password", password));
        assertThat(reply.status()).isEqualTo(200);
        return new Tokens(reply.body().get("accessToken").asString(), reply.body().get("refreshToken").asString());
    }

    Tokens signUp(String email) {
        register(email);
        assertThat(call("POST", "/auth/verify-email", null, Map.of("token", mailedToken(email))).status())
                .isEqualTo(204);
        return signIn(email, PASSWORD);
    }

    JsonNode ok(Tokens who, String method, String path, Object body) {
        var reply = call(method, path, who.access(), body);
        assertThat(reply.status()).as(method + " " + path + " " + reply.raw().body()).isIn(200, 201, 204);
        return reply.body();
    }

    /** Administration needs two-step sign-in. */
    void enableTwoStep(Tokens who) throws Exception {
        var secret = ok(who, "POST", "/auth/mfa/setup", Map.of("password", PASSWORD)).get("secret").asString();
        var alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        var bits = new StringBuilder();
        for (var c : secret.toCharArray()) {
            bits.append(String.format("%5s", Integer.toBinaryString(alphabet.indexOf(c))).replace(' ', '0'));
        }
        var key = new byte[bits.length() / 8];
        for (var i = 0; i < key.length; i++) key[i] = (byte) Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2);
        var mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(key, "HmacSHA1"));
        var hash = mac.doFinal(ByteBuffer.allocate(8).putLong(System.currentTimeMillis() / 30_000).array());
        var value = ByteBuffer.wrap(hash, hash[hash.length - 1] & 15, 4).getInt() & 0x7fffffff;
        ok(who, "POST", "/auth/mfa/enable", Map.of("code", "%06d".formatted(value % 1_000_000)));
    }
}
