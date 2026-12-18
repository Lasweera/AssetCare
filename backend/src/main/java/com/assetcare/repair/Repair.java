package com.assetcare.repair;

import com.assetcare.asset.VerificationStatus;
import com.assetcare.common.Errors;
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
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
public class Repair {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    private String issue;
    private String description;
    private String diagnosis;
    private String actions;
    private String providerName;
    private String technician;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private RepairStatus status = RepairStatus.REPORTED;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private VerificationStatus verification = VerificationStatus.OWNER_REPORTED;
    private LocalDate startedOn;
    private LocalDate completedOn;
    @Column(precision = 14, scale = 2) private BigDecimal labourCost;
    @Column(precision = 14, scale = 2) private BigDecimal partsCost;
    @JdbcTypeCode(SqlTypes.CHAR) @Column(length = 3) private String currency;
    @Version private Integer version;
    private UUID createdById;
    @CreationTimestamp private Instant createdAt;
    @UpdateTimestamp private Instant updatedAt;

    protected Repair() {}

    Repair(UUID assetId, UUID workspaceId, UUID createdById) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
        this.createdById = createdById;
    }

    /** The owner's own edit. Changing what a provider submitted makes it the owner's claim again. */
    void describe(RepairController.RepairRequest r) {
        var changesFindings = !Objects.equals(diagnosis, r.diagnosis()) || !Objects.equals(actions, r.actions())
                || !same(labourCost, r.labourCost()) || !same(partsCost, r.partsCost())
                || !Objects.equals(currency, r.currency()) || !Objects.equals(providerName, r.providerName());
        if (changesFindings) verification = VerificationStatus.OWNER_REPORTED;
        issue = r.issue();
        description = r.description();
        diagnosis = r.diagnosis();
        actions = r.actions();
        providerName = r.providerName();
        technician = r.technician();
        labourCost = r.labourCost();
        partsCost = r.partsCost();
        currency = r.currency();
    }

    void moveTo(RepairStatus target) {
        if (!status.next().contains(target)) {
            throw Errors.conflict("A repair cannot go from " + status + " to " + target);
        }
        status = target;
        if (target == RepairStatus.IN_PROGRESS && startedOn == null) startedOn = LocalDate.now(ZoneOffset.UTC);
        if (target == RepairStatus.COMPLETED) completedOn = LocalDate.now(ZoneOffset.UTC);
    }

    void diagnosed(String findings, String provider, String by, BigDecimal labour, BigDecimal parts, String money) {
        diagnosis = findings;
        providerName = provider;
        technician = by;
        labourCost = labour;
        partsCost = parts;
        currency = money;
        verification = VerificationStatus.PROVIDER_SUBMITTED;
    }

    void workDone(String done, BigDecimal labour, BigDecimal parts, String money) {
        actions = done;
        labourCost = labour;
        partsCost = parts;
        currency = money;
        verification = VerificationStatus.PROVIDER_SUBMITTED;
    }

    /** level is what approval amounts to: more when the provider has been checked. */
    void approveSubmission(VerificationStatus level) { verification = level; }

    /** The owner disputes what the provider submitted, so work carries on. */
    void reopen() {
        status = RepairStatus.IN_PROGRESS;
        completedOn = null;
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    UUID getId() { return id; }
    Integer getVersion() { return version; }
    UUID getAssetId() { return assetId; }
    UUID getWorkspaceId() { return workspaceId; }
    String getIssue() { return issue; }
    String getDescription() { return description; }
    String getDiagnosis() { return diagnosis; }
    String getActions() { return actions; }
    String getProviderName() { return providerName; }
    String getTechnician() { return technician; }
    RepairStatus getStatus() { return status; }
    VerificationStatus getVerification() { return verification; }
    LocalDate getStartedOn() { return startedOn; }
    LocalDate getCompletedOn() { return completedOn; }
    BigDecimal getLabourCost() { return labourCost; }
    BigDecimal getPartsCost() { return partsCost; }
    String getCurrency() { return currency; }
    Instant getCreatedAt() { return createdAt; }
}
