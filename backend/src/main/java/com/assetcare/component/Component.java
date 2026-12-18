package com.assetcare.component;

import com.assetcare.asset.AssetCondition;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "asset_component")
public class Component {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    private String name;
    private String manufacturer;
    private String model;
    private String serialNumber;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private AssetCondition condition;
    private LocalDate installedOn;
    private LocalDate removedOn;
    private UUID replacesId;
    private UUID repairId;
    @CreationTimestamp private Instant createdAt;

    protected Component() {}

    Component(UUID assetId, UUID workspaceId, ComponentRecords.NewComponent c, UUID replacesId, UUID repairId) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
        this.name = c.name();
        this.manufacturer = c.manufacturer();
        this.model = c.model();
        this.serialNumber = c.serialNumber();
        this.condition = c.condition();
        this.installedOn = c.installedOn();
        this.replacesId = replacesId;
        this.repairId = repairId;
    }

    void remove(LocalDate on) { removedOn = on; }

    UUID getId() { return id; }
    UUID getAssetId() { return assetId; }
    UUID getWorkspaceId() { return workspaceId; }
    String getName() { return name; }
    String getManufacturer() { return manufacturer; }
    String getModel() { return model; }
    String getSerialNumber() { return serialNumber; }
    AssetCondition getCondition() { return condition; }
    LocalDate getInstalledOn() { return installedOn; }
    LocalDate getRemovedOn() { return removedOn; }
    UUID getReplacesId() { return replacesId; }
    UUID getRepairId() { return repairId; }
}
