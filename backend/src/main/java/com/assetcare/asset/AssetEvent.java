package com.assetcare.asset;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Append-only timeline entry. */
@Entity
public class AssetEvent {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    private String type;
    private Instant occurredAt = Instant.now();
    private String summary;
    private UUID actorId;
    private String source = "OWNER";
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private VerificationStatus verification = VerificationStatus.OWNER_REPORTED;
    private UUID recordId;
    @CreationTimestamp private Instant createdAt;

    protected AssetEvent() {}

    AssetEvent(UUID assetId, UUID workspaceId, UUID actorId, String type, String summary, UUID recordId) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
        this.actorId = actorId;
        this.type = type;
        this.summary = summary;
        this.recordId = recordId;
    }

    AssetEvent submittedByProvider(VerificationStatus status) {
        verification = status;
        source = "PROVIDER";
        return this;
    }

    public UUID getId() { return id; }
    public UUID getAssetId() { return assetId; }
    public UUID getWorkspaceId() { return workspaceId; }
    public String getType() { return type; }
    public Instant getOccurredAt() { return occurredAt; }
    public String getSummary() { return summary; }
    public UUID getActorId() { return actorId; }
    public String getSource() { return source; }
    public VerificationStatus getVerification() { return verification; }
    public UUID getRecordId() { return recordId; }
}
