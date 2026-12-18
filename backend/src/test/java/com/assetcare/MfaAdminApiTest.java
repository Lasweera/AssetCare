package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class MfaAdminApiTest extends ApiTestSupport {
    /** What an authenticator app does, written separately from the server's own code. */
    private static String code(String secret, long step) throws Exception {
        var alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        var bits = new StringBuilder();
        for (var c : secret.toCharArray()) {
            bits.append(String.format("%5s", Integer.toBinaryString(alphabet.indexOf(c))).replace(' ', '0'));
        }
        var key = new byte[bits.length() / 8];
        for (var i = 0; i < key.length; i++) key[i] = (byte) Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2);
        var mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(key, "HmacSHA1"));
        var hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
        var value = ByteBuffer.wrap(hash, hash[hash.length - 1] & 15, 4).getInt() & 0x7fffffff;
        return "%06d".formatted(value % 1_000_000);
    }

    private static long step() {
        return System.currentTimeMillis() / 30_000;
    }

    private Reply login(String email, String code) {
        return call("POST", "/auth/login", null, code == null
                ? Map.of("email", email, "password", PASSWORD)
                : Map.of("email", email, "password", PASSWORD, "code", code));
    }

    /** Turns it on with the previous step's code, leaving later steps unused. */
    private String[] enable(String token) throws Exception {
        var secret = call("POST", "/auth/mfa/setup", token, Map.of("password", PASSWORD)).body().get("secret").asString();
        var reply = call("POST", "/auth/mfa/enable", token, Map.of("code", code(secret, step() - 1)));
        assertThat(reply.status()).isEqualTo(200);
        return new String[] {secret, reply.body().get("recoveryCodes").get(0).asString()};
    }

    @Test
    void signInNeedsACodeAndEachCodeWorksOnce() throws Exception {
        var token = signUp("mfa@example.test").access();
        var made = enable(token);

        assertThat(login("mfa@example.test", null).body().get("detail").asString()).contains("authenticator");
        assertThat(login("mfa@example.test", "000000").status()).isEqualTo(401);
        var current = code(made[0], step());
        assertThat(login("mfa@example.test", current).status()).isEqualTo(200);
        assertThat(login("mfa@example.test", current).status()).isEqualTo(401);
        assertThat(login("mfa@example.test", made[1]).status()).isEqualTo(200);
        assertThat(login("mfa@example.test", made[1]).status()).isEqualTo(401);
    }

    @Test
    void administrationIsOnlyForListedAccountsWithTwoStepSignIn() throws Exception {
        var admin = signUp("admin@example.test").access();
        var other = signUp("someone@example.test").access();
        assertThat(call("GET", "/admin/overview", other, null).status()).isEqualTo(404);
        assertThat(call("GET", "/admin/overview", admin, null).status()).isEqualTo(403);
        enable(admin);

        assertThat(call("GET", "/admin/overview", admin, null).body().get("users").asInt()).isEqualTo(2);
        var found = call("GET", "/admin/users?q=someone", admin, null).body();
        assertThat(found.get("total").asInt()).isEqualTo(1);
        var id = found.get("items").get(0).get("id").asString();

        assertThat(call("POST", "/admin/users/" + id + "/suspend", admin, null).status()).isEqualTo(204);
        assertThat(call("GET", "/users/me", other, null).status()).isEqualTo(401);
        assertThat(login("someone@example.test", null).status()).isEqualTo(401);
        assertThat(call("POST", "/admin/users/" + id + "/restore", admin, null).status()).isEqualTo(204);
        assertThat(login("someone@example.test", null).status()).isEqualTo(200);
        assertThat(call("GET", "/admin/audit", admin, null).body().toString()).contains("admin.user_suspended");
    }
}
