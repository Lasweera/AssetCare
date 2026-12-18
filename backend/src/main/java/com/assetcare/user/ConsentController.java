package com.assetcare.user;

import com.assetcare.common.Errors;
import com.assetcare.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Optional processing is off until the person agrees to it, and every change of mind is kept. */
@RestController
@RequestMapping("/api/v1/users/me/consents")
class ConsentController {
    enum Purpose {
        /** Sending notification text through Google to reach the phone. */
        PUSH_NOTIFICATIONS(false),
        /** Reading text out of documents on this server, to suggest what to record. */
        AUTOMATIC_READING(true);

        /** Nothing leaves this server, so this one is on until turned off. */
        final boolean byDefault;

        Purpose(boolean byDefault) {
            this.byDefault = byDefault;
        }
    }

    record Consent(Purpose purpose, boolean granted, Instant recordedAt) {}

    record Choice(@NotNull Boolean granted) {}

    private final JdbcClient db;

    ConsentController(JdbcClient db) {
        this.db = db;
    }

    @GetMapping
    List<Consent> list(@AuthenticationPrincipal AuthUser user) {
        return Arrays.stream(Purpose.values())
                .map(purpose -> db.sql("""
                        select granted, recorded_at from user_consent
                        where user_id = ? and purpose = ? order by id desc limit 1""")
                        .params(user.id(), purpose.name())
                        .query((row, i) -> new Consent(purpose, row.getBoolean("granted"),
                                instant(row.getTimestamp("recorded_at"))))
                        .optional()
                        .orElse(new Consent(purpose, purpose.byDefault, null)))
                .toList();
    }

    @PutMapping("/{purpose}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void choose(@AuthenticationPrincipal AuthUser user, @PathVariable String purpose, @Valid @RequestBody Choice body) {
        if (Arrays.stream(Purpose.values()).noneMatch(p -> p.name().equals(purpose))) {
            throw Errors.notFound("Unknown purpose");
        }
        db.sql("insert into user_consent (user_id, purpose, granted) values (?, ?, ?)")
                .params(user.id(), purpose, body.granted())
                .update();
    }

    private static Instant instant(Timestamp time) {
        return time.toInstant();
    }
}
