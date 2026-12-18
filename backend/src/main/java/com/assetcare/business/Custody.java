package com.assetcare.business;

import com.assetcare.asset.Asset;
import com.assetcare.asset.Timeline;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Where an asset is and who holds it. */
@Service
public class Custody {
    private final JdbcClient db;
    private final Timeline timeline;

    Custody(JdbcClient db, Timeline timeline) {
        this.db = db;
        this.timeline = timeline;
    }

    /** Call when the asset leaves the workspace: nothing stays assigned or waiting. */
    public void release(UUID assetId) {
        // Sharing belonged to the old workspace and must not come back with the asset.
        db.sql("delete from asset_share where asset_id = ?").param(assetId).update();
        db.sql("update asset_assignment set returned_at = now() where asset_id = ? and returned_at is null")
                .param(assetId).update();
        db.sql("update asset_movement set status = 'CANCELLED' where asset_id = ? and status = 'PENDING'")
                .param(assetId).update();
    }

    String custodian(UUID assetId) {
        return db.sql("select assignee_name from asset_assignment where asset_id = ? and returned_at is null")
                .param(assetId).query(String.class).optional().orElse(null);
    }

    /** Applies an approved move. Call inside a transaction. */
    void place(Asset asset, UUID locationId, UUID actorId) {
        asset.moveTo(locationId);
        var name = db.sql("select name from location where id = ?").param(locationId).query(String.class).single();
        timeline.add(asset, actorId, "movement.completed", "Moved to " + name, null);
    }

    /** A move made directly by someone who may approve it. */
    void moveNow(Asset asset, UUID locationId, String reason, UUID actorId) {
        // This supersedes any request still waiting.
        db.sql("update asset_movement set status = 'CANCELLED' where asset_id = ? and status = 'PENDING'")
                .param(asset.getId()).update();
        db.sql("""
                insert into asset_movement (asset_id, workspace_id, from_location_id, to_location_id, reason,
                    moved_by_id, custodian_name, decided_by_id, decided_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, now())""")
                .params(asset.getId(), asset.getWorkspaceId(), asset.getLocationId(), locationId, reason, actorId,
                        custodian(asset.getId()), actorId)
                .update();
        place(asset, locationId, actorId);
    }
}
