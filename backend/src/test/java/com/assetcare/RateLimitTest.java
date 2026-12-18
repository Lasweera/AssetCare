package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "app.auth-rate-limit=3")
class RateLimitTest extends ApiTestSupport {
    @Test
    void limitsSignInAttempts() {
        var statuses = new ArrayList<Integer>();
        for (var i = 0; i < 5; i++) {
            statuses.add(call("POST", "/auth/login", null,
                    Map.of("email", "nobody@example.com", "password", "wrong")).status());
        }
        assertThat(statuses).contains(429);
    }
}
