package com.assetcare.document;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

@Entity
public class DocumentVersion {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID documentId;
    private int version;
    private String storageKey;
    private String originalName;
    private String mimeType;
    private int sizeBytes;
    private String sha256;
    private UUID uploadedById;
    @CreationTimestamp private Instant createdAt;

    protected DocumentVersion() {}

    DocumentVersion(UUID documentId, int version, String storageKey, String originalName, String mimeType,
            int sizeBytes, String sha256, UUID uploadedById) {
        this.documentId = documentId;
        this.version = version;
        this.storageKey = storageKey;
        this.originalName = originalName;
        this.mimeType = mimeType;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
        this.uploadedById = uploadedById;
    }

    UUID getId() { return id; }
    UUID getDocumentId() { return documentId; }
    int getVersion() { return version; }
    String getStorageKey() { return storageKey; }
    String getOriginalName() { return originalName; }
    String getMimeType() { return mimeType; }
    int getSizeBytes() { return sizeBytes; }
    String getSha256() { return sha256; }
    Instant getCreatedAt() { return createdAt; }
}
