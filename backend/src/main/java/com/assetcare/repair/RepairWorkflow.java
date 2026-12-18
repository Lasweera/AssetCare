package com.assetcare.repair;

import com.assetcare.asset.Asset;
import com.assetcare.asset.Timeline;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** What follows every status change, whoever makes it. */
@Service
class RepairWorkflow {
    static final List<RepairStatus> CLOSED = List.of(RepairStatus.COMPLETED, RepairStatus.CANCELLED);
    private static final List<RepairStatus> ON_THE_BENCH =
            List.of(RepairStatus.IN_PROGRESS, RepairStatus.AWAITING_PARTS);

    private final RepairRepository repairs;
    private final Timeline timeline;

    RepairWorkflow(RepairRepository repairs, Timeline timeline) {
        this.repairs = repairs;
        this.timeline = timeline;
    }

    /** Call inside the transaction that changed the repair. */
    void changed(Asset asset, Repair repair, UUID actorId, String type, String what) {
        repairs.saveAndFlush(repair);
        asset.underRepair(repairs.countByAssetIdAndWorkspaceIdAndStatusIn(
                asset.getId(), asset.getWorkspaceId(), ON_THE_BENCH) > 0);
        timeline.add(asset, actorId, type, what + ": " + repair.getIssue(), repair.getId(), repair.getVerification());
    }
}
