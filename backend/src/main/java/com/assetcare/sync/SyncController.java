package com.assetcare.sync;

import com.assetcare.common.Errors;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/sync")
class SyncController {
    record Changed(UUID assetId, List<String> changed) {}

    /**
     * removed: the workspace no longer holds these, so the device must delete its copies.
     * next: if not null, there is more; ask again with the same since and after=next.
     */
    record Changes(long cursor, List<Changed> assets, List<UUID> removed, UUID next) {}

    private record Row(UUID assetId, String kinds, boolean held) {}

    private static final int PAGE = 500;
    private static final UUID START = new UUID(0, 0);

    private final JdbcClient db;
    private final AccessService access;

    SyncController(JdbcClient db, AccessService access) {
        this.db = db;
        this.access = access;
    }

    /**
     * What to fetch again since the given cursor; 0 means everything. Read every page, then send the
     * first page's cursor next time. An asset may be listed again although nothing is new, but a
     * change is never skipped.
     */
    @GetMapping("/changes") @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Changes changes(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @RequestParam(defaultValue = "0") long since, @RequestParam(required = false) UUID after) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        if (since < 0) throw Errors.badRequest("since cannot be negative");
        // Everything older than the oldest transaction still running is settled.
        var cursor = db.sql("select pg_snapshot_xmin(pg_current_snapshot())::text::bigint")
                .query(Long.class).single();
        var rows = db.sql("""
                select c.asset_id, c.kinds, a.id is not null as held
                from (select asset_id, string_agg(distinct kind, ',' order by kind) as kinds from change_log
                        where workspace_id = :ws and tx >= :since and asset_id > :after
                        group by asset_id order by asset_id limit :limit) c
                    left join asset a on a.id = c.asset_id and a.workspace_id = :ws
                order by c.asset_id""")
                .param("ws", workspaceId).param("since", since).param("after", after == null ? START : after)
                .param("limit", PAGE + 1).query(Row.class).list();
        var page = rows.size() > PAGE ? rows.subList(0, PAGE) : rows;
        return new Changes(cursor,
                page.stream().filter(Row::held)
                        .map(r -> new Changed(r.assetId(), List.of(r.kinds().split(",")))).toList(),
                page.stream().filter(r -> !r.held()).map(Row::assetId).toList(),
                rows.size() > PAGE ? page.getLast().assetId() : null);
    }
}
