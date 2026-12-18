package com.assetcare.qr;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A random, revocable identifier printed on an asset. It identifies; it never authenticates. */
@Entity
public class QrCode {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private String token;
    @Column(name = "is_public") private boolean publicView;
    @JdbcTypeCode(SqlTypes.ARRAY) private List<String> publicFields;
    private Instant expiresAt;
    private Instant revokedAt;
    @CreationTimestamp private Instant createdAt;

    protected QrCode() {}

    QrCode(UUID assetId, String token) {
        this.assetId = assetId;
        this.token = token;
    }

    void share(boolean publicView, List<String> fields, Instant expiresAt) {
        this.publicView = publicView;
        this.publicFields = List.copyOf(fields);
        this.expiresAt = expiresAt;
    }

    void revoke() {
        if (revokedAt == null) revokedAt = Instant.now();
    }

    boolean isUsable() {
        return revokedAt == null && (expiresAt == null || expiresAt.isAfter(Instant.now()));
    }

    UUID getId() { return id; }
    UUID getAssetId() { return assetId; }
    String getToken() { return token; }
    boolean isPublicView() { return publicView; }
    List<String> getPublicFields() { return publicFields; }
    Instant getExpiresAt() { return expiresAt; }
    Instant getRevokedAt() { return revokedAt; }
    Instant getCreatedAt() { return createdAt; }
}
