package com.assetcare.auth;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

/** One row per signed-in device. The refresh token rotates inside the row. */
@Entity
public class Session {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID userId;
    private String refreshTokenHash;
    /** Hash of the token just rotated out. Seeing it again means the token was copied. */
    private String previousTokenHash;
    private String userAgent;
    private String ipAddress;
    private Instant expiresAt;
    private Instant revokedAt;
    private Instant lastUsedAt = Instant.now();
    @CreationTimestamp private Instant createdAt;

    protected Session() {}

    Session(UUID userId, String refreshTokenHash, Instant expiresAt, String userAgent, String ipAddress) {
        this.userId = userId;
        this.refreshTokenHash = refreshTokenHash;
        this.expiresAt = expiresAt;
        this.userAgent = userAgent;
        this.ipAddress = ipAddress;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getUserAgent() { return userAgent; }
    public String getIpAddress() { return ipAddress; }
    public Instant getLastUsedAt() { return lastUsedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
