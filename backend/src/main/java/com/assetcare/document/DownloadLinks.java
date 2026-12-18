package com.assetcare.document;

import com.assetcare.common.Errors;
import com.assetcare.common.SecretCipher;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class DownloadLinks {
    static final int SECONDS = 60;

    record Link(String url, Instant expiresAt) {}

    private final SecretCipher cipher;

    DownloadLinks(SecretCipher cipher) {
        this.cipher = cipher;
    }

    Link to(UUID versionId) {
        var expires = Instant.now().plusSeconds(SECONDS);
        var sealed = Base64.getDecoder().decode(cipher.encrypt("file:" + versionId + ":" + expires.getEpochSecond()));
        return new Link("/api/v1/public/files/" + Base64.getUrlEncoder().withoutPadding().encodeToString(sealed), expires);
    }

    UUID open(String token) {
        try {
            var sealed = Base64.getEncoder().encodeToString(Base64.getUrlDecoder().decode(token));
            var parts = cipher.decrypt(sealed).split(":");
            if (parts.length == 3 && parts[0].equals("file")
                    && Instant.now().getEpochSecond() < Long.parseLong(parts[2])) {
                return UUID.fromString(parts[1]);
            }
        } catch (RuntimeException e) {
            // A damaged or made-up token is treated like an expired one.
        }
        throw Errors.notFound("This link has expired");
    }
}
