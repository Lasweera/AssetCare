package com.assetcare.maintenance;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface PlanRepository extends JpaRepository<MaintenancePlan, UUID> {
    List<MaintenancePlan> findByAssetIdAndWorkspaceIdOrderByCreatedAt(UUID assetId, UUID workspaceId);

    Optional<MaintenancePlan> findByIdAndAssetIdAndWorkspaceId(UUID id, UUID assetId, UUID workspaceId);

    /** Plans for assets the workspace still owns. */
    @Query("""
            select p from MaintenancePlan p, Asset a
            where a.id = p.assetId and a.workspaceId = :workspaceId and p.workspaceId = :workspaceId
              and a.archivedAt is null and p.active = true""")
    List<MaintenancePlan> findActive(UUID workspaceId);
}
