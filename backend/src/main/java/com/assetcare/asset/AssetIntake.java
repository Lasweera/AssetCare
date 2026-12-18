package com.assetcare.asset;

import java.util.UUID;
import org.springframework.stereotype.Service;

/** Registration on behalf of another module. The usual permission check still applies. */
@Service
public class AssetIntake {
    private final AssetService service;

    AssetIntake(AssetService service) {
        this.service = service;
    }

    public Asset register(UUID userId, UUID workspaceId, AssetDetails details) {
        return service.register(userId, workspaceId, details).asset();
    }
}
