package com.assetcare.asset;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.UUID;

@Entity
public class AssetCategory {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    /** Null for platform defaults. */
    private UUID workspaceId;
    private UUID parentId;
    private String name;

    protected AssetCategory() {}

    AssetCategory(UUID workspaceId, UUID parentId, String name) {
        this.workspaceId = workspaceId;
        this.parentId = parentId;
        this.name = name;
    }

    public UUID getId() { return id; }
    public UUID getWorkspaceId() { return workspaceId; }
    public UUID getParentId() { return parentId; }
    public String getName() { return name; }
}
