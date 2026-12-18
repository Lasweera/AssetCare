package com.assetcare.asset;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class OwnershipHistory {
    private final OwnershipRepository periods;

    OwnershipHistory(OwnershipRepository periods) {
        this.periods = periods;
    }

    /** The name is what the asset was called while the outgoing owner had it. */
    public void start(UUID assetId, UUID workspaceId, UUID transferId, String name) {
        periods.findByAssetIdOrderByStartedAt(assetId).stream()
                .filter(p -> p.getEndedAt() == null)
                .forEach(p -> p.end(name));
        periods.save(new OwnershipPeriod(assetId, workspaceId, transferId));
    }

    /** Periods in which this workspace owned an asset it no longer has, newest first. */
    public List<OwnershipPeriod> former(UUID workspaceId) {
        return periods.findFormer(workspaceId);
    }

    public List<OwnershipPeriod> of(UUID assetId) {
        return periods.findByAssetIdOrderByStartedAt(assetId);
    }
}
