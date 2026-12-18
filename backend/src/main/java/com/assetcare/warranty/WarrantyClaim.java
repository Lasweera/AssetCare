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

@Entity
public class WarrantyClaim {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID warrantyId;
    private LocalDate submittedOn;
    private String reference;
    private String reason;
    @Enumerated(EnumType.STRING) private ClaimStatus status = ClaimStatus.SUBMITTED;
    private String notes;
    private String resolution;
    @CreationTimestamp private Instant createdAt;

    protected WarrantyClaim() {}

    WarrantyClaim(UUID warrantyId) {
        this.warrantyId = warrantyId;
    }

    void apply(WarrantyController.ClaimRequest r) {
        submittedOn = r.submittedOn();
        reference = r.reference();
        reason = r.reason();
        status = r.status() == null ? ClaimStatus.SUBMITTED : r.status();
        notes = r.notes();
        resolution = r.resolution();
    }

    UUID getId() { return id; }
    LocalDate getSubmittedOn() { return submittedOn; }
    String getReference() { return reference; }
    String getReason() { return reason; }
    ClaimStatus getStatus() { return status; }
    String getNotes() { return notes; }
    String getResolution() { return resolution; }
}
