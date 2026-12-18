package com.assetcare.document;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface DocumentRepository extends JpaRepository<Document, UUID> {
    List<Document> findByAssetIdAndWorkspaceIdAndDeletedAtIsNullOrderByCreatedAt(UUID assetId, UUID workspaceId);

    Optional<Document> findByIdAndAssetIdAndWorkspaceIdAndDeletedAtIsNull(UUID id, UUID assetId, UUID workspaceId);

    @Query(value = """
            select exists (select 1 from (
                select id, asset_id, workspace_id from repair
                union all select id, asset_id, workspace_id from maintenance_record
                union all select id, asset_id, workspace_id from inspection) r
            where r.id = :recordId and r.asset_id = :assetId and r.workspace_id = :workspaceId)""", nativeQuery = true)
    boolean recordExists(UUID recordId, UUID assetId, UUID workspaceId);
}
