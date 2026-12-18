package com.assetcare.repair;

import com.assetcare.asset.Asset;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Opens a repair for someone whose right to report it was checked elsewhere. */
@Service
public class RepairIntake {
    private final RepairWorkflow workflow;

    RepairIntake(RepairWorkflow workflow) {
        this.workflow = workflow;
    }

    /** Call inside a transaction. */
    public void report(Asset asset, UUID userId, String issue, String description) {
        var repair = new Repair(asset.getId(), asset.getWorkspaceId(), userId);
        repair.describe(new RepairController.RepairRequest(issue, description, null, null, null, null, null, null,
                null, null));
        workflow.changed(asset, repair, userId, "repair.reported", "Damage reported");
    }
}
