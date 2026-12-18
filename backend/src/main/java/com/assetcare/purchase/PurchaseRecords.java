package com.assetcare.purchase;

import com.assetcare.asset.RecordCategory;
import com.assetcare.asset.RecordVisibility;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class PurchaseRecords {
    private final PurchaseRepository purchases;
    private final RecordVisibility visibility;

    PurchaseRecords(PurchaseRepository purchases, RecordVisibility visibility) {
        this.purchases = purchases;
        this.visibility = visibility;
    }

    /** The caller must already have checked access to the asset. */
    public List<PurchaseView> visible(UUID assetId, UUID workspaceId) {
        var sources = visibility.sources(assetId, workspaceId, RecordCategory.PURCHASE);
        return purchases.findByAssetIdAndWorkspaceIdInOrderByCreatedAt(assetId, sources).stream()
                .map(p -> PurchaseView.of(p, workspaceId))
                .toList();
    }
}
