package com.assetcare.inspection;

import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.Timeline;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Inspections are a point-in-time record: a mistake is corrected by inspecting again. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/assets/{assetId}/inspections")
class InspectionController {
    private final InspectionRepository inspections;
    private final InspectionRecords records;
    private final AssetAccess assets;
    private final Timeline timeline;

    InspectionController(InspectionRepository inspections, InspectionRecords records, AssetAccess assets,
            Timeline timeline) {
        this.inspections = inspections;
        this.records = records;
        this.assets = assets;
        this.timeline = timeline;
    }

    @GetMapping
    List<InspectionRecords.InspectionView> list(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return records.visible(assetId, workspaceId);
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
    public InspectionRecords.InspectionView create(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId,
            @Valid @RequestBody InspectionRecords.NewInspection body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var latest = records.visible(assetId, workspaceId).stream().map(InspectionRecords.InspectionView::inspectedAt)
                .reduce((a, b) -> b);
        var inspection = inspections.saveAndFlush(new Inspection(assetId, workspaceId, user.id(), body));
        // Back-dated entries do not overwrite what a newer inspection found.
        if (latest.isEmpty() || !inspection.getInspectedAt().isBefore(latest.get())) {
            asset.assessed(inspection.getCondition());
        }
        timeline.add(asset, user.id(), "inspection.recorded",
                "Inspection recorded: condition " + inspection.getCondition(), inspection.getId());
        return InspectionRecords.view(inspection, workspaceId);
    }
}
