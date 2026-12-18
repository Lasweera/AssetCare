package com.assetcare.warranty;

import com.assetcare.asset.RecordCategory;
import com.assetcare.asset.RecordVisibility;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class WarrantyRecords {
    private final WarrantyRepository warranties;
    private final RecordVisibility visibility;

    WarrantyRecords(WarrantyRepository warranties, RecordVisibility visibility) {
        this.warranties = warranties;
        this.visibility = visibility;
    }

    /** The caller must already have checked access to the asset. */
    public List<WarrantyView> visible(UUID assetId, UUID workspaceId) {
        var sources = visibility.sources(assetId, workspaceId, RecordCategory.WARRANTY);
        return warranties.findByAssetIdAndWorkspaceIdInOrderByEndsOn(assetId, sources).stream()
                .map(w -> WarrantyView.of(w, workspaceId))
                .toList();
    }
}
