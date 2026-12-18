package com.assetcare.asset;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface RecordGrantRepository extends JpaRepository<RecordGrant, UUID> {
    @Query("""
            select g.sourceWorkspaceId from RecordGrant g
            where g.assetId = :assetId and g.recipientWorkspaceId = :recipient and g.category = :category""")
    List<UUID> findSources(UUID assetId, UUID recipient, RecordCategory category);

    boolean existsByAssetIdAndSourceWorkspaceIdAndRecipientWorkspaceIdAndCategory(
            UUID assetId, UUID sourceWorkspaceId, UUID recipientWorkspaceId, RecordCategory category);
}
