package com.assetcare.asset;

import java.util.Collection;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface AssetEventRepository extends JpaRepository<AssetEvent, UUID> {
    /** Own events, the neutral milestones everyone sees, and events for shared categories. */
    @Query("""
            select e from AssetEvent e where e.assetId = :assetId and e.type like concat(:prefix, '%') and (
                e.workspaceId = :workspaceId
                or e.type in :milestones
                or (e.workspaceId in :purchaseSources and e.type like 'purchase.%')
                or (e.workspaceId in :warrantySources and e.type like 'warranty.%')
                or (e.workspaceId in :repairSources and e.type like 'repair.%')
                or (e.workspaceId in :maintenanceSources and e.type like 'maintenance.%')
                or (e.workspaceId in :inspectionSources and e.type like 'inspection.%')
                or (e.workspaceId in :componentSources and e.type like 'component.%'))""")
    Page<AssetEvent> findVisible(UUID assetId, UUID workspaceId, Collection<String> milestones,
            Collection<UUID> purchaseSources, Collection<UUID> warrantySources, Collection<UUID> repairSources,
            Collection<UUID> maintenanceSources, Collection<UUID> inspectionSources,
            Collection<UUID> componentSources, String prefix, Pageable page);
}
