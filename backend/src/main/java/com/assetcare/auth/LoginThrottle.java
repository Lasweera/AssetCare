package com.assetcare.auth;

import com.assetcare.common.Counters;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Slows password guessing against one address from many clients. Applies to unknown addresses too,
 * so it does not reveal which exist. The price: someone can lock another person out for 15 minutes.
 */
@Component
class LoginThrottle {
    private static final int MAX_FAILURES = 20;
    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final Counters counters;

    LoginThrottle(Counters counters) {
        this.counters = counters;
    }

    void check(String email) {
        if (counters.count(key(email)) >= MAX_FAILURES) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later.");
        }
    }

    void failed(String email) {
        counters.hit(key(email), WINDOW);
    }

    void succeeded(String email) {
        counters.clear(key(email));
    }

    private static String key(String email) {
        return "login " + email;
    }
}
