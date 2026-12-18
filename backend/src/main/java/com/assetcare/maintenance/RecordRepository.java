package com.assetcare.maintenance;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface RecordRepository extends JpaRepository<MaintenanceRecord, UUID> {
    List<MaintenanceRecord> findByAssetIdAndWorkspaceIdInOrderByCreatedAt(UUID assetId, Collection<UUID> workspaceIds);

    Optional<MaintenanceRecord> findByIdAndAssetIdAndWorkspaceId(UUID id, UUID assetId, UUID workspaceId);
}
