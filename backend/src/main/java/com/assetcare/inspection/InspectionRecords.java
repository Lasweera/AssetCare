package com.assetcare.inspection;

import com.assetcare.asset.AssetCondition;
import com.assetcare.asset.RecordCategory;
import com.assetcare.asset.RecordVisibility;
import com.assetcare.common.Text;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class InspectionRecords {
    public record ChecklistItem(@NotBlank @Size(max = 160) String item, boolean passed, @Size(max = 500) String note) {}

    public record NewInspection(
            @PastOrPresent Instant inspectedAt,
            @NotNull AssetCondition condition,
            @Size(max = 100) List<@NotNull @Valid ChecklistItem> checklist,
            @Size(max = 4000) String observations,
            @Size(max = 4000) String defects,
            @Size(max = 2000) String recommendation) {
        public NewInspection {
            checklist = checklist == null ? List.of() : checklist;
            observations = Text.clean(observations);
            defects = Text.clean(defects);
            recommendation = Text.clean(recommendation);
        }
    }

    /** A previous owner's inspector is not named. */
    public record InspectionView(UUID id, Instant inspectedAt, UUID inspectorId, AssetCondition condition,
            List<ChecklistItem> checklist, String observations, String defects, String recommendation,
            boolean fromPreviousOwner) {}

    private final InspectionRepository inspections;
    private final RecordVisibility visibility;

    InspectionRecords(InspectionRepository inspections, RecordVisibility visibility) {
        this.inspections = inspections;
        this.visibility = visibility;
    }

    /** The caller must already have checked access to the asset. */
    public List<InspectionView> visible(UUID assetId, UUID workspaceId) {
        var sources = visibility.sources(assetId, workspaceId, RecordCategory.INSPECTION);
        return inspections.findByAssetIdAndWorkspaceIdInOrderByInspectedAt(assetId, sources).stream()
                .map(i -> view(i, workspaceId))
                .toList();
    }

    static InspectionView view(Inspection i, UUID viewer) {
        var shared = !i.getWorkspaceId().equals(viewer);
        return new InspectionView(i.getId(), i.getInspectedAt(), shared ? null : i.getInspectorId(), i.getCondition(),
                i.getChecklist(), i.getObservations(), i.getDefects(), i.getRecommendation(), shared);
    }
}
