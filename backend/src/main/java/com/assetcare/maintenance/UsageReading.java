package com.assetcare.maintenance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
public class UsageReading {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    private String unit;
    @Column(precision = 14, scale = 2) private BigDecimal value;
    private Instant readAt;

    protected UsageReading() {}

    UsageReading(UUID assetId, UUID workspaceId, String unit, BigDecimal value, Instant readAt) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
        this.unit = unit;
        this.value = value;
        this.readAt = readAt;
    }

    UUID getId() { return id; }
    String getUnit() { return unit; }
    BigDecimal getValue() { return value; }
    Instant getReadAt() { return readAt; }
}
