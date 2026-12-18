package com.assetcare.maintenance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
public class MaintenanceRecord {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    private UUID planId;
    private String title;
    private String description;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private MaintenanceStatus status;
    private LocalDate scheduledOn;
    private Instant completedAt;
    private UUID assigneeId;
    private String providerName;
    @Column(precision = 14, scale = 2) private BigDecimal cost;
    @JdbcTypeCode(SqlTypes.CHAR) @Column(length = 3) private String currency;
    private String partsUsed;
    private String notes;
    @Version private Integer version;
    @CreationTimestamp private Instant createdAt;
    @UpdateTimestamp private Instant updatedAt;

    protected MaintenanceRecord() {}

    MaintenanceRecord(UUID assetId, UUID workspaceId, UUID planId) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
        this.planId = planId;
    }

    void apply(String title, MaintenanceController.Work w, MaintenanceStatus status, LocalDate scheduledOn) {
        this.title = title;
        this.status = status;
        this.scheduledOn = scheduledOn;
        completedAt = status != MaintenanceStatus.COMPLETED ? null
                : w.completedAt() == null ? Instant.now() : w.completedAt();
        description = w.description();
        assigneeId = w.assigneeId();
        providerName = w.providerName();
        cost = w.cost();
        currency = w.currency();
        partsUsed = w.partsUsed();
        notes = w.notes();
    }

    UUID getId() { return id; }
    Integer getVersion() { return version; }
    UUID getWorkspaceId() { return workspaceId; }
    UUID getPlanId() { return planId; }
    String getTitle() { return title; }
    String getDescription() { return description; }
    MaintenanceStatus getStatus() { return status; }
    LocalDate getScheduledOn() { return scheduledOn; }
    Instant getCompletedAt() { return completedAt; }
    UUID getAssigneeId() { return assigneeId; }
    String getProviderName() { return providerName; }
    BigDecimal getCost() { return cost; }
    String getCurrency() { return currency; }
    String getPartsUsed() { return partsUsed; }
    String getNotes() { return notes; }
}
