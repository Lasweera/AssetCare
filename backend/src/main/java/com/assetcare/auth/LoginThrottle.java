package com.assetcare.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Slows password guessing against one address from many clients. Applies to unknown addresses too,
 * so it does not reveal which exist. The price: someone can lock another person out for 15 minutes.
 * In memory, like the request limit, so it is per instance.
 */
@Component
class LoginThrottle {
    private static final int MAX_FAILURES = 20;
    private static final Duration WINDOW = Duration.ofMinutes(15);

    private record Failures(Instant since, int count) {}

    private final ConcurrentHashMap<String, Failures> failures = new ConcurrentHashMap<>();

    void check(String email) {
        var entry = failures.get(email);
        if (entry != null && entry.count() >= MAX_FAILURES && entry.since().plus(WINDOW).isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later.");
        }
    }

    void failed(String email) {
        var now = Instant.now();
        if (failures.size() > 10_000) failures.values().removeIf(f -> f.since().plus(WINDOW).isBefore(now));
        failures.compute(email, (key, old) -> old == null || old.since().plus(WINDOW).isBefore(now)
                ? new Failures(now, 1) : new Failures(old.since(), old.count() + 1));
    }

    void succeeded(String email) {
        failures.remove(email);
    }
}
