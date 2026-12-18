package com.assetcare.component;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ComponentRepository extends JpaRepository<Component, UUID> {
    List<Component> findByAssetIdAndWorkspaceIdInOrderByCreatedAt(UUID assetId, Collection<UUID> workspaceIds);
}
