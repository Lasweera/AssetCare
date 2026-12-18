package com.assetcare.warranty;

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
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
public class Warranty {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    private String name;
    private String provider;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private WarrantyType type;
    private LocalDate startsOn;
    private LocalDate endsOn;
    private String coverage;
    private String exclusions;
    private String claimContact;
    private UUID documentId;
    private UUID componentId;
    @CreationTimestamp private Instant createdAt;
    @UpdateTimestamp private Instant updatedAt;

    protected Warranty() {}

    Warranty(UUID assetId, UUID workspaceId) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
    }

    void apply(WarrantyController.WarrantyRequest r) {
        name = r.name();
        provider = r.provider();
        type = r.type();
        startsOn = r.startsOn();
        endsOn = r.endsOn();
        coverage = r.coverage();
        exclusions = r.exclusions();
        claimContact = r.claimContact();
        documentId = r.documentId();
        componentId = r.componentId();
    }

    UUID getId() { return id; }
    UUID getAssetId() { return assetId; }
    UUID getWorkspaceId() { return workspaceId; }
    String getName() { return name; }
    String getProvider() { return provider; }
    WarrantyType getType() { return type; }
    LocalDate getStartsOn() { return startsOn; }
    LocalDate getEndsOn() { return endsOn; }
    String getCoverage() { return coverage; }
    String getExclusions() { return exclusions; }
    String getClaimContact() { return claimContact; }
    UUID getDocumentId() { return documentId; }
    UUID getComponentId() { return componentId; }
}
