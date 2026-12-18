package com.assetcare.asset;

import com.assetcare.common.Errors;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Every asset-scoped action starts here: membership first, then the asset within that workspace. */
@Service
public class AssetAccess {
    private final AccessService access;
    private final AssetRepository assets;

    AssetAccess(AccessService access, AssetRepository assets) {
        this.access = access;
        this.assets = assets;
    }

    public Asset require(UUID userId, UUID workspaceId, UUID assetId, Permission permission) {
        access.require(userId, workspaceId, permission);
        return assets.findByIdAndWorkspaceId(assetId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Asset not found"));
    }

    /** For changes: an archived asset is read-only until it is restored. */
    public Asset requireActive(UUID userId, UUID workspaceId, UUID assetId, Permission permission) {
        var asset = require(userId, workspaceId, assetId, permission);
        if (asset.isArchived()) throw Errors.conflict("Restore the asset before changing it");
        return asset;
    }
}
