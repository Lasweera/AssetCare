package com.assetcare.repair;

import com.assetcare.asset.RecordCategory;
import com.assetcare.asset.RecordVisibility;
import com.assetcare.asset.VerificationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class RepairRecords {
    public record RepairView(UUID id, UUID assetId, String issue, String description, String diagnosis,
            String actions, String providerName, String technician, RepairStatus status,
            VerificationStatus verification, LocalDate startedOn, LocalDate completedOn, BigDecimal labourCost,
            BigDecimal partsCost, BigDecimal totalCost, String currency, Instant reportedAt,
            boolean fromPreviousOwner, Integer version) {}

    private final RepairRepository repairs;
    private final RecordVisibility visibility;

    RepairRecords(RepairRepository repairs, RecordVisibility visibility) {
        this.repairs = repairs;
        this.visibility = visibility;
    }

    /** The caller must already have checked access to the asset. */
    public List<RepairView> visible(UUID assetId, UUID workspaceId) {
        var sources = visibility.sources(assetId, workspaceId, RecordCategory.REPAIR);
        return repairs.findByAssetIdAndWorkspaceIdInOrderByCreatedAt(assetId, sources).stream()
                .map(r -> view(r, workspaceId))
                .toList();
    }

    /** A previous owner's costs and technician stay private. */
    static RepairView view(Repair r, UUID viewer) {
        var shared = !r.getWorkspaceId().equals(viewer);
        var labour = shared ? null : r.getLabourCost();
        var parts = shared ? null : r.getPartsCost();
        var total = labour == null ? parts : parts == null ? labour : labour.add(parts);
        return new RepairView(r.getId(), r.getAssetId(), r.getIssue(), r.getDescription(), r.getDiagnosis(),
                r.getActions(), r.getProviderName(), shared ? null : r.getTechnician(), r.getStatus(),
                r.getVerification(), r.getStartedOn(), r.getCompletedOn(), labour, parts, total,
                shared ? null : r.getCurrency(), r.getCreatedAt(), shared, r.getVersion());
    }
}
