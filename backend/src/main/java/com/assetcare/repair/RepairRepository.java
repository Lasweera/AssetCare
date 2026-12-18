package com.assetcare.repair;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface RepairRepository extends JpaRepository<Repair, UUID> {
    List<Repair> findByAssetIdAndWorkspaceIdInOrderByCreatedAt(UUID assetId, Collection<UUID> workspaceIds);

    Optional<Repair> findByIdAndAssetIdAndWorkspaceId(UUID id, UUID assetId, UUID workspaceId);

    @Query("""
            select r from Repair r, Asset a
            where a.id = r.assetId and a.workspaceId = :workspaceId and r.workspaceId = :workspaceId
              and r.status not in :closed
            order by r.createdAt""")
    List<Repair> findOpen(UUID workspaceId, Collection<RepairStatus> closed);

    long countByAssetIdAndWorkspaceIdAndStatusIn(UUID assetId, UUID workspaceId, Collection<RepairStatus> statuses);
}
