package com.assetcare.inspection;

import com.assetcare.asset.AssetCondition;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class Inspection {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    private Instant inspectedAt;
    private UUID inspectorId;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private AssetCondition condition;
    @JdbcTypeCode(SqlTypes.JSON) private List<InspectionRecords.ChecklistItem> checklist;
    private String observations;
    private String defects;
    private String recommendation;

    protected Inspection() {}

    Inspection(UUID assetId, UUID workspaceId, UUID inspectorId, InspectionRecords.NewInspection r) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
        this.inspectorId = inspectorId;
        this.inspectedAt = r.inspectedAt() == null ? Instant.now() : r.inspectedAt();
        this.condition = r.condition();
        this.checklist = r.checklist();
        this.observations = r.observations();
        this.defects = r.defects();
        this.recommendation = r.recommendation();
    }

    UUID getId() { return id; }
    UUID getWorkspaceId() { return workspaceId; }
    Instant getInspectedAt() { return inspectedAt; }
    UUID getInspectorId() { return inspectorId; }
    AssetCondition getCondition() { return condition; }
    List<InspectionRecords.ChecklistItem> getChecklist() { return checklist; }
    String getObservations() { return observations; }
    String getDefects() { return defects; }
    String getRecommendation() { return recommendation; }
}
