package com.assetcare.business;

import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.AssetCatalog;
import com.assetcare.asset.AssetCondition;
import com.assetcare.asset.Timeline;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Physical stock checks. The list of expected assets is fixed when the audit starts.
 * A scanned QR code is resolved to an asset by GET /api/v1/qr/{token} and then verified here.
 */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/audits")
class AuditController {
    record StartRequest(@NotBlank @Size(max = 160) String name, UUID locationId, LocalDate scheduledOn) {
        StartRequest { name = Text.clean(name); }
    }

    /** Identify the asset by id, or by the AssetCare ID printed on it. */
    record Verify(UUID assetId, @Size(max = 40) String publicCode, UUID foundLocationId, AssetCondition condition,
            @Size(max = 500) String note) {
        Verify {
            publicCode = Text.clean(publicCode);
            note = Text.clean(note);
        }
    }

    enum Action { NOTE, MOVE_TO_FOUND, MARK_LOST }

    record Resolve(Action action, @NotBlank @Size(max = 500) String resolution) {
        Resolve {
            action = action == null ? Action.NOTE : action;
            resolution = Text.clean(resolution);
        }
    }

    record Audit(UUID id, String name, UUID locationId, LocalDate scheduledOn, String status,
            OffsetDateTime createdAt, OffsetDateTime completedAt, int total, int pending, int discrepancies) {}

    record Item(UUID id, UUID assetId, String publicCode, String assetName, UUID expectedLocationId,
            boolean expected, String result, UUID foundLocationId, String condition, String note,
            UUID verifiedById, OffsetDateTime verifiedAt, String resolution, String discrepancy) {}

    record Detail(Audit audit, List<Item> items) {}

    /** Missing, somewhere else than expected, or not on the list at all. */
    static final String DISCREPANCY = """
            case when i.result = 'MISSING' then 'MISSING'
                 when not i.expected then 'UNEXPECTED'
                 when i.result = 'FOUND' and i.expected_location_id is not null and i.found_location_id is not null
                      and i.found_location_id <> i.expected_location_id then 'WRONG_LOCATION'
            end""";

    private static final String AUDITS = """
            select d.id, d.name, d.location_id, d.scheduled_on, d.status, d.created_at, d.completed_at,
                count(i.id)::int as total,
                (count(i.id) filter (where i.result = 'PENDING'))::int as pending,
                (count(i.id) filter (where %s is not null and i.resolution is null))::int as discrepancies
            from asset_audit d left join asset_audit_item i on i.audit_id = d.id
            where d.workspace_id = :workspaceId""".formatted(DISCREPANCY);

    private final JdbcClient db;
    private final AccessService access;
    private final AssetAccess assets;
    private final AssetCatalog catalog;
    private final Custody custody;
    private final Lookup lookup;
    private final Timeline timeline;

    AuditController(JdbcClient db, AccessService access, AssetAccess assets, AssetCatalog catalog, Custody custody,
            Lookup lookup, Timeline timeline) {
        this.db = db;
        this.access = access;
        this.assets = assets;
        this.catalog = catalog;
        this.custody = custody;
        this.lookup = lookup;
        this.timeline = timeline;
    }

    @GetMapping
    List<Audit> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql(AUDITS + " group by d.id order by d.created_at desc")
                .param("workspaceId", workspaceId).query(Audit.class).list();
    }

    @GetMapping("/{auditId}")
    Detail get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId, @PathVariable UUID auditId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        var audit = audit(workspaceId, auditId);
        var items = db.sql("""
                select i.id, i.asset_id, a.public_code, a.name as asset_name, i.expected_location_id, i.expected,
                    i.result, i.found_location_id, i.condition::text as condition, i.note, i.verified_by_id,
                    i.verified_at, i.resolution, %s as discrepancy
                from asset_audit_item i join asset a on a.id = i.asset_id
                where i.audit_id = ? order by a.name""".formatted(DISCREPANCY))
                .param(auditId).query(Item.class).list();
        return new Detail(audit, items);
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
    public Audit start(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody StartRequest body) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        lookup.location(workspaceId, body.locationId());
        var id = db.sql("""
                insert into asset_audit (workspace_id, name, location_id, scheduled_on, created_by_id)
                values (?, ?, ?, ?, ?) returning id""")
                .params(workspaceId, body.name(), body.locationId(), body.scheduledOn(), user.id())
                .query(UUID.class).single();
        db.sql("""
                insert into asset_audit_item (audit_id, asset_id, expected_location_id)
                select :audit, a.id, a.location_id from asset a
                where a.workspace_id = :workspace and a.archived_at is null
                    and a.status not in ('SOLD', 'DISPOSED', 'TRANSFERRED')
                    and (cast(:location as uuid) is null or a.location_id = cast(:location as uuid))""")
                .param("audit", id).param("workspace", workspaceId).param("location", body.locationId())
                .update();
        return audit(workspaceId, id);
    }

    @PostMapping("/{auditId}/verify") @Transactional
    public Detail verify(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID auditId, @Valid @RequestBody Verify body) {
        access.require(user.id(), workspaceId, Permission.WRITE_ASSETS);
        open(workspaceId, auditId);
        lookup.location(workspaceId, body.foundLocationId());
        var assetId = body.assetId() != null ? body.assetId()
                : db.sql("select id from asset where public_code = ? and workspace_id = ?")
                        .params(body.publicCode(), workspaceId).query(UUID.class).optional()
                        .orElseThrow(() -> Errors.notFound("Asset not found"));
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        db.sql("""
                insert into asset_audit_item (audit_id, asset_id, expected_location_id, expected, result,
                    found_location_id, condition, note, verified_by_id, verified_at)
                values (?, ?, ?, false, 'FOUND', ?, cast(? as asset_condition), ?, ?, now())
                on conflict (audit_id, asset_id) do update set result = 'FOUND',
                    found_location_id = excluded.found_location_id, condition = excluded.condition,
                    note = excluded.note, verified_by_id = excluded.verified_by_id, verified_at = now()""")
                .params(auditId, assetId, asset.getLocationId(), body.foundLocationId(),
                        body.condition() == null ? null : body.condition().name(), body.note(), user.id())
                .update();
        if (body.condition() != null) asset.assessed(body.condition());
        return get(user, workspaceId, auditId);
    }

    /** Anything still unverified is recorded as missing. */
    @PostMapping("/{auditId}/complete") @Transactional
    public Detail complete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID auditId) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        open(workspaceId, auditId);
        db.sql("update asset_audit_item set result = 'MISSING' where audit_id = ? and result = 'PENDING'")
                .param(auditId).update();
        db.sql("update asset_audit set status = 'COMPLETED', completed_at = now() where id = ?")
                .param(auditId).update();
        return get(user, workspaceId, auditId);
    }

    @PostMapping("/{auditId}/items/{itemId}/resolve") @Transactional
    public Detail resolve(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID auditId, @PathVariable UUID itemId, @Valid @RequestBody Resolve body) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        var item = get(user, workspaceId, auditId).items().stream()
                .filter(i -> i.id().equals(itemId) && i.discrepancy() != null && i.resolution() == null)
                .findFirst()
                .orElseThrow(() -> Errors.notFound("No open discrepancy"));
        if (body.action() != Action.NOTE) {
            // The asset may have been transferred since the audit.
            var asset = catalog.find(item.assetId())
                    .filter(a -> a.getWorkspaceId().equals(workspaceId) && !a.isArchived())
                    .orElseThrow(() -> Errors.conflict("The asset is no longer here"));
            if (body.action() == Action.MARK_LOST) {
                if (!"MISSING".equals(item.discrepancy())) throw Errors.badRequest("Only a missing asset can be lost");
                asset.lost();
                timeline.add(asset, user.id(), "audit.marked_lost", "Marked lost after an audit", auditId);
            } else {
                if (item.foundLocationId() == null) throw Errors.badRequest("No location was recorded");
                lookup.location(workspaceId, item.foundLocationId());
                if (!Objects.equals(asset.getLocationId(), item.foundLocationId())) {
                    custody.moveNow(asset, item.foundLocationId(), "Found here during an audit", user.id());
                }
            }
        }
        db.sql("update asset_audit_item set resolution = ? where id = ?").params(body.resolution(), itemId).update();
        return get(user, workspaceId, auditId);
    }

    private Audit audit(UUID workspaceId, UUID auditId) {
        return db.sql(AUDITS + " and d.id = :id group by d.id")
                .param("workspaceId", workspaceId).param("id", auditId).query(Audit.class).optional()
                .orElseThrow(() -> Errors.notFound("Audit not found"));
    }

    private void open(UUID workspaceId, UUID auditId) {
        if (!audit(workspaceId, auditId).status().equals("OPEN")) throw Errors.conflict("This audit is complete");
    }
}
