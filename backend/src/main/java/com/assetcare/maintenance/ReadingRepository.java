package com.assetcare.maintenance;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ReadingRepository extends JpaRepository<UsageReading, UUID> {
    List<UsageReading> findByAssetIdAndWorkspaceIdInOrderByReadAt(UUID assetId, Collection<UUID> workspaceIds);

    Optional<UsageReading> findFirstByAssetIdAndWorkspaceIdInAndUnitOrderByValueDesc(
            UUID assetId, Collection<UUID> workspaceIds, String unit);
}
