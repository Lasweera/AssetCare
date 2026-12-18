package com.assetcare.transfer;

import com.assetcare.asset.RecordCategory;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class OwnershipTransfer {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID fromWorkspaceId;
    private UUID toWorkspaceId;
    private String recipientEmail;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private TransferStatus status = TransferStatus.PENDING;
    @JdbcTypeCode(SqlTypes.ARRAY) private List<String> sharedCategories;
    private UUID initiatedById;
    private Instant expiresAt;
    private Instant respondedAt;
    @CreationTimestamp private Instant createdAt;

    protected OwnershipTransfer() {}

    OwnershipTransfer(UUID assetId, UUID fromWorkspaceId, String recipientEmail, Set<RecordCategory> shared,
            UUID initiatedById, Instant expiresAt) {
        this.assetId = assetId;
        this.fromWorkspaceId = fromWorkspaceId;
        this.recipientEmail = recipientEmail;
        this.sharedCategories = shared.stream().map(Enum::name).sorted().toList();
        this.initiatedById = initiatedById;
        this.expiresAt = expiresAt;
    }

    void acceptedInto(UUID workspaceId) { toWorkspaceId = workspaceId; }

    Set<RecordCategory> shared() {
        return sharedCategories.stream().map(RecordCategory::valueOf).collect(Collectors.toSet());
    }

    UUID getId() { return id; }
    UUID getAssetId() { return assetId; }
    UUID getFromWorkspaceId() { return fromWorkspaceId; }
    String getRecipientEmail() { return recipientEmail; }
    TransferStatus getStatus() { return status; }
    UUID getInitiatedById() { return initiatedById; }
    Instant getExpiresAt() { return expiresAt; }
    Instant getRespondedAt() { return respondedAt; }
    Instant getCreatedAt() { return createdAt; }
}
