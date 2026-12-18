package com.assetcare.asset;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Lets a later owner read one category of an earlier owner's records. */
@Entity
@Table(name = "asset_record_grant")
public class RecordGrant {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID sourceWorkspaceId;
    private UUID recipientWorkspaceId;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private RecordCategory category;
    private UUID transferId;
    @CreationTimestamp private Instant createdAt;

    protected RecordGrant() {}

    RecordGrant(UUID assetId, UUID sourceWorkspaceId, UUID recipientWorkspaceId, RecordCategory category,
            UUID transferId) {
        this.assetId = assetId;
        this.sourceWorkspaceId = sourceWorkspaceId;
        this.recipientWorkspaceId = recipientWorkspaceId;
        this.category = category;
        this.transferId = transferId;
    }
}
