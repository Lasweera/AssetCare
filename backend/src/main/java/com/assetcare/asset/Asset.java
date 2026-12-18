package com.assetcare.asset;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
public class Asset {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    /** Permanent AssetCare identity. Survives ownership changes. */
    private String publicCode;
    /** The current owner. */
    private UUID workspaceId;
    private UUID categoryId;
    private String name;
    private String description;
    private String brand;
    private String manufacturer;
    private String model;
    private String serialNumber;
    private String sku;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private AssetStatus status = AssetStatus.ACTIVE;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private AssetCondition condition;
    @JdbcTypeCode(SqlTypes.JSON) private Map<String, String> customFields;
    @JdbcTypeCode(SqlTypes.ARRAY) private List<String> tags;
    private UUID locationId;
    private String barcode;
    private String externalProductId;
    private String conditionLabel;
    private String assetType;
    private String acquisitionMethod;
    private String ownershipStatus;
    private String statusLabel;
    /** Written with SQL, so saving the asset leaves it alone. */
    @jakarta.persistence.Column(insertable = false, updatable = false) private UUID photoDocumentId;
    @Version private Integer version;
    private Instant archivedAt;
    private UUID createdById;
    @CreationTimestamp private Instant createdAt;
    @UpdateTimestamp private Instant updatedAt;

    protected Asset() {}

    Asset(UUID workspaceId, String publicCode, UUID createdById) {
        this.workspaceId = workspaceId;
        this.publicCode = publicCode;
        this.createdById = createdById;
    }

    /** Replaces every owner-editable field. */
    void apply(AssetDetails d) {
        categoryId = d.categoryId();
        name = d.name();
        description = d.description();
        brand = d.brand();
        manufacturer = d.manufacturer();
        model = d.model();
        serialNumber = d.serialNumber();
        sku = d.sku();
        barcode = d.barcode();
        externalProductId = d.externalProductId();
        conditionLabel = d.conditionLabel();
        assetType = d.assetType();
        acquisitionMethod = d.acquisitionMethod();
        ownershipStatus = d.ownershipStatus();
        statusLabel = d.statusLabel();
        status = d.status() == null ? AssetStatus.ACTIVE : d.status();
        condition = d.condition();
        customFields = d.customFields();
        tags = d.tags() == null ? List.of() : List.copyOf(d.tags());
    }

    /**
     * Moves the asset to a new owner. Free text the previous owner wrote for themselves is cleared,
     * and so is a custom category, which belongs to their workspace.
     */
    public void transferTo(UUID newWorkspaceId, boolean keepCategory) {
        workspaceId = newWorkspaceId;
        locationId = null;
        if (!keepCategory) categoryId = null;
        description = null;
        customFields = null;
        // How the last owner came by it, and their names for things, are theirs.
        acquisitionMethod = null;
        ownershipStatus = null;
        statusLabel = null;
        tags = List.of();
        status = AssetStatus.ACTIVE;
    }

    public void moveTo(UUID location) {
        locationId = location;
    }

    public void checkedOut() {
        var before = status;
        if (status == AssetStatus.ACTIVE || status == AssetStatus.AVAILABLE) status = AssetStatus.IN_USE;
        if (status != before) statusLabel = null;
    }

    public void checkedIn(AssetCondition returned) {
        var before = status;
        condition = returned;
        if (returned == AssetCondition.DAMAGED || returned == AssetCondition.NON_FUNCTIONAL) {
            status = AssetStatus.DAMAGED;
        } else if (status == AssetStatus.IN_USE) {
            status = AssetStatus.AVAILABLE;
        }
        if (status != before) statusLabel = null;
    }

    public void damaged() {
        var before = status;
        status = AssetStatus.DAMAGED;
        if (status != before) statusLabel = null;
    }

    public void lost() {
        var before = status;
        status = AssetStatus.LOST;
        if (status != before) statusLabel = null;
    }

    public UUID getLocationId() { return locationId; }
    public String getBarcode() { return barcode; }
    public String getExternalProductId() { return externalProductId; }
    public String getConditionLabel() { return conditionLabel; }
    public String getAssetType() { return assetType; }
    public String getAcquisitionMethod() { return acquisitionMethod; }
    public String getOwnershipStatus() { return ownershipStatus; }
    public String getStatusLabel() { return statusLabel; }
    public UUID getPhotoDocumentId() { return photoDocumentId; }

    public void assessed(AssetCondition latest) {
        condition = latest;
    }

    /** Only moves between "in service" and "under repair"; lost, sold and the like are left alone. */
    public void underRepair(boolean open) {
        var before = status;
        if (open && (status == AssetStatus.ACTIVE || status == AssetStatus.IN_USE || status == AssetStatus.AVAILABLE
                || status == AssetStatus.DAMAGED)) {
            status = AssetStatus.UNDER_REPAIR;
        } else if (!open && status == AssetStatus.UNDER_REPAIR) {
            status = AssetStatus.ACTIVE;
        }
        if (status != before) statusLabel = null;
    }

    void archive() { archivedAt = Instant.now(); }
    void restore() { archivedAt = null; }

    public UUID getId() { return id; }
    public String getPublicCode() { return publicCode; }
    public UUID getWorkspaceId() { return workspaceId; }
    public UUID getCategoryId() { return categoryId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getBrand() { return brand; }
    public String getManufacturer() { return manufacturer; }
    public String getModel() { return model; }
    public String getSerialNumber() { return serialNumber; }
    public String getSku() { return sku; }
    public AssetStatus getStatus() { return status; }
    public AssetCondition getCondition() { return condition; }
    public Map<String, String> getCustomFields() { return customFields; }
    public List<String> getTags() { return tags; }
    public Integer getVersion() { return version; }
    public Instant getArchivedAt() { return archivedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public boolean isArchived() { return archivedAt != null; }
}
