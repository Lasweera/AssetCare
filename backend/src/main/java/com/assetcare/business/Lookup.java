package com.assetcare.business;

import com.assetcare.common.Errors;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Ids supplied by a caller must belong to the workspace before anything points at them. */
@Component
class Lookup {
    private final JdbcClient db;

    Lookup(JdbcClient db) {
        this.db = db;
    }

    void location(UUID workspaceId, UUID id) {
        check("select count(*) from location where id = ? and workspace_id = ? and archived_at is null",
                id, workspaceId, "Unknown location");
    }

    void department(UUID workspaceId, UUID id) {
        check("select count(*) from department where id = ? and workspace_id = ? and archived_at is null",
                id, workspaceId, "Unknown department");
    }

    private void check(String sql, UUID id, UUID workspaceId, String message) {
        if (id != null && db.sql(sql).params(id, workspaceId).query(Integer.class).single() == 0) {
            throw Errors.badRequest(message);
        }
    }
}
