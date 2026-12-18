package com.assetcare.maintenance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class MaintenancePlan {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    private String title;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private ScheduleKind kind;
    private Integer intervalDays;
    private String usageUnit;
    @Column(precision = 14, scale = 2) private BigDecimal usageInterval;
    private LocalDate nextDueOn;
    @Column(precision = 14, scale = 2) private BigDecimal nextDueUsage;
    private boolean active = true;
    private String purpose = "MAINTENANCE";
    @CreationTimestamp private Instant createdAt;

    protected MaintenancePlan() {}

    MaintenancePlan(UUID assetId, UUID workspaceId) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
    }

    void apply(MaintenanceController.PlanRequest r) {
        title = r.title();
        kind = r.kind();
        intervalDays = r.intervalDays();
        usageUnit = r.usageUnit();
        usageInterval = r.usageInterval();
        nextDueOn = r.nextDueOn();
        nextDueUsage = r.nextDueUsage();
        active = r.active() == null || r.active();
        purpose = r.purpose() == null ? "MAINTENANCE" : r.purpose();
    }

    /** Moves to the next occurrence, counting from when the work was actually done or skipped. */
    void advance(LocalDate on, BigDecimal usage) {
        if (kind == ScheduleKind.USAGE_BASED) {
            nextDueUsage = (usage == null ? nextDueUsage : usage).add(usageInterval);
        } else if (kind != ScheduleKind.ONE_TIME && intervalDays != null) {
            nextDueOn = on.plusDays(intervalDays);
        } else {
            active = false;
        }
    }

    UUID getId() { return id; }
    UUID getAssetId() { return assetId; }
    String getTitle() { return title; }
    ScheduleKind getKind() { return kind; }
    Integer getIntervalDays() { return intervalDays; }
    String getUsageUnit() { return usageUnit; }
    BigDecimal getUsageInterval() { return usageInterval; }
    LocalDate getNextDueOn() { return nextDueOn; }
    BigDecimal getNextDueUsage() { return nextDueUsage; }
    boolean isActive() { return active; }
    String getPurpose() { return purpose; }
}
