package com.assetcare.inspection;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface InspectionRepository extends JpaRepository<Inspection, UUID> {
    List<Inspection> findByAssetIdAndWorkspaceIdInOrderByInspectedAt(UUID assetId, Collection<UUID> workspaceIds);
}
