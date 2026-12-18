package com.assetcare.asset;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface AssetCategoryRepository extends JpaRepository<AssetCategory, UUID> {
    @Query("select c from AssetCategory c where c.workspaceId is null or c.workspaceId = :workspaceId order by c.name")
    List<AssetCategory> findVisible(UUID workspaceId);

    @Query("select c from AssetCategory c where c.id = :id and (c.workspaceId is null or c.workspaceId = :workspaceId)")
    Optional<AssetCategory> findVisibleById(UUID id, UUID workspaceId);

    @Query("select c.id from AssetCategory c where c.parentId = :parentId and (c.workspaceId is null or c.workspaceId = :workspaceId)")
    List<UUID> findChildIds(UUID parentId, UUID workspaceId);
}
