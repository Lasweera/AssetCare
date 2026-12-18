package com.assetcare.asset;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Lookups with no membership check, for QR resolution only.
 * Callers must decide what may be shown. Everything else goes through AssetAccess.
 */
@Service
public class AssetCatalog {
    private final AssetRepository assets;
    private final AssetCategoryRepository categories;

    AssetCatalog(AssetRepository assets, AssetCategoryRepository categories) {
        this.assets = assets;
        this.categories = categories;
    }

    public Optional<Asset> find(UUID assetId) {
        return assets.findById(assetId);
    }

    public boolean isDefaultCategory(UUID categoryId) {
        return categoryId != null
                && categories.findById(categoryId).map(c -> c.getWorkspaceId() == null).orElse(false);
    }

    public String categoryName(UUID categoryId) {
        return categoryId == null ? null : categories.findById(categoryId).map(AssetCategory::getName).orElse(null);
    }
}
