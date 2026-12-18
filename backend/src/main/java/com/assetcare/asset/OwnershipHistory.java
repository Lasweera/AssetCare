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

    public void start(UUID assetId, UUID workspaceId, UUID transferId) {
        periods.findByAssetIdOrderByStartedAt(assetId).stream()
                .filter(p -> p.getEndedAt() == null)
                .forEach(OwnershipPeriod::end);
        periods.save(new OwnershipPeriod(assetId, workspaceId, transferId));
    }

    public List<OwnershipPeriod> of(UUID assetId) {
        return periods.findByAssetIdOrderByStartedAt(assetId);
    }
}
