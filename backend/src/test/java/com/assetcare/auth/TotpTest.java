package com.assetcare.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class TotpTest {
    /** The SHA-1 test values published in RFC 6238, cut to six digits. */
    @Test
    void matchesThePublishedValues() {
        var key = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        assertThat(Totp.code(key, 59 / 30)).isEqualTo("287082");
        assertThat(Totp.code(key, 1111111109L / 30)).isEqualTo("081804");
        assertThat(Totp.code(key, 2000000000L / 30)).isEqualTo("279037");
    }

    @Test
    void acceptsOneStepEitherSideOnly() {
        var secret = Totp.newSecret();
        var now = 1_800_000_000L;
        assertThat(Totp.matchingStep(secret, Totp.code(secret, now / 30 - 1), now)).isEqualTo(now / 30 - 1);
        assertThat(Totp.matchingStep(secret, Totp.code(secret, now / 30 - 3), now)).isNull();
    }
}
