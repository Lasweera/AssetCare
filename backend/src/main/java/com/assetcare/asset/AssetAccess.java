package com.assetcare.asset;

import org.springframework.jdbc.core.simple.JdbcClient;
import com.assetcare.common.Errors;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Every asset-scoped action starts here: membership first, then the asset within that workspace. */
@Service
public class AssetAccess {
    private final AccessService access;
    private final AssetRepository assets;
    private final JdbcClient db;

    AssetAccess(AccessService access, AssetRepository assets, JdbcClient db) {
        this.db = db;
        this.access = access;
        this.assets = assets;
    }

    public Asset require(UUID userId, UUID workspaceId, UUID assetId, Permission permission) {
        var covered = access.covers(userId, workspaceId, permission);
        if (!covered) requireShare(userId, workspaceId, assetId, permission);
        return assets.findByIdAndWorkspaceId(assetId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Asset not found"));
    }

    /**
     * Without access to the whole workspace, a person may still hold this one asset: shared with them, or in the
     * place or team they manage. That never reaches archiving, public sharing or transfer.
     */
    private void requireShare(UUID userId, UUID workspaceId, UUID assetId, Permission permission) {
        var canWrite = db.sql("""
                select bool_or(can_write) from (
                    select can_write from asset_share
                    where workspace_id = :w and user_id = :u and asset_id = :a
                    union all
                    select true from workspace_member m join asset x on x.workspace_id = m.workspace_id
                    where m.workspace_id = :w and m.user_id = :u and x.id = :a and m.role = 'MANAGER'
                        and (x.location_id = m.limit_location_id or exists (
                            select 1 from asset_assignment h left join workspace_member p on p.id = h.member_id
                            where h.asset_id = x.id and h.returned_at is null
                                and coalesce(h.department_id, p.department_id) = m.limit_department_id))
                ) held""")
                .param("w", workspaceId).param("u", userId).param("a", assetId)
                .query((row, i) -> (Boolean) row.getObject(1)).list().getFirst();
        var allowed = canWrite != null && (permission == Permission.READ_ASSETS
                || permission == Permission.WRITE_ASSETS && canWrite);
        if (!allowed) throw Errors.forbidden("Your role does not allow this");
    }

    /** For changes: an archived asset is read-only until it is restored. */
    public Asset requireActive(UUID userId, UUID workspaceId, UUID assetId, Permission permission) {
        var asset = require(userId, workspaceId, assetId, permission);
        if (asset.isArchived()) throw Errors.conflict("Restore the asset before changing it");
        return asset;
    }
}
