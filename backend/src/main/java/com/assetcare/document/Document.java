package com.assetcare.document;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class Document {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private DocumentType type;
    private String title;
    private LocalDate expiresOn;
    private Instant deletedAt;
    private UUID createdById;
    private UUID recordId;
    @CreationTimestamp private Instant createdAt;

    protected Document() {}

    Document(UUID assetId, UUID workspaceId, DocumentType type, String title, LocalDate expiresOn,
            UUID createdById, UUID recordId) {
        this.recordId = recordId;
        this.assetId = assetId;
        this.workspaceId = workspaceId;
        this.type = type;
        this.title = title;
        this.expiresOn = expiresOn;
        this.createdById = createdById;
    }

    void delete() { deletedAt = Instant.now(); }

    UUID getId() { return id; }
    UUID getRecordId() { return recordId; }
    UUID getAssetId() { return assetId; }
    UUID getWorkspaceId() { return workspaceId; }
    boolean isDeleted() { return deletedAt != null; }
    DocumentType getType() { return type; }
    String getTitle() { return title; }
    LocalDate getExpiresOn() { return expiresOn; }
    Instant getCreatedAt() { return createdAt; }
}
