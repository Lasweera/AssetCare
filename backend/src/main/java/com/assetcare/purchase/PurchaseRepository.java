package com.assetcare.purchase;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface PurchaseRepository extends JpaRepository<Purchase, UUID> {
    List<Purchase> findByAssetIdAndWorkspaceIdInOrderByCreatedAt(UUID assetId, java.util.Collection<UUID> workspaceIds);

    Optional<Purchase> findByIdAndAssetIdAndWorkspaceId(UUID id, UUID assetId, UUID workspaceId);
}
