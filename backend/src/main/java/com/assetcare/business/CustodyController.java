package com.assetcare.business;

import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.AssetCatalog;
import com.assetcare.asset.AssetCondition;
import com.assetcare.asset.Timeline;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.repair.RepairIntake;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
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

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class CustodyController {
    record CheckOut(UUID memberId, UUID departmentId, @FutureOrPresent LocalDate dueBackOn,
            @Size(max = 500) String note) {
        CheckOut { note = Text.clean(note); }
    }

    record CheckIn(@NotNull AssetCondition condition, @Size(max = 500) String note) {
        CheckIn { note = Text.clean(note); }
    }

    record MoveRequest(@NotNull UUID toLocationId, @Size(max = 500) String reason) {
        MoveRequest { reason = Text.clean(reason); }
    }

    record Decision(@NotNull Boolean approved) {}

    record Damage(@NotBlank @Size(max = 200) String issue, @Size(max = 4000) String description) {
        Damage {
            issue = Text.clean(issue);
            description = Text.clean(description);
        }
    }

    record Assignment(UUID id, UUID memberId, UUID departmentId, String assigneeName, OffsetDateTime assignedAt,
            LocalDate dueBackOn, OffsetDateTime returnedAt, String note, String returnCondition, String returnNote) {}

    record Movement(UUID id, UUID assetId, String assetName, String fromLocation, String toLocation, String reason,
            String custodianName, String status, OffsetDateTime movedAt, UUID movedById, UUID decidedById,
            OffsetDateTime decidedAt) {}

    record MyAsset(UUID assetId, String publicCode, String name, String brand, String model, String serialNumber,
            String location, LocalDate dueBackOn) {}

    private static final String MOVEMENTS = """
            select v.id, v.asset_id, a.name as asset_name, f.name as from_location, t.name as to_location, v.reason,
                v.custodian_name, v.status, v.moved_at, v.moved_by_id, v.decided_by_id, v.decided_at
            from asset_movement v join asset a on a.id = v.asset_id
                left join location f on f.id = v.from_location_id left join location t on t.id = v.to_location_id
            where v.workspace_id = :workspaceId""";

    private final JdbcClient db;
    private final AssetAccess assets;
    private final AssetCatalog catalog;
    private final AccessService access;
    private final Custody custody;
    private final Lookup lookup;
    private final Timeline timeline;
    private final RepairIntake repairs;

    CustodyController(JdbcClient db, AssetAccess assets, AssetCatalog catalog, AccessService access, Custody custody,
            Lookup lookup, Timeline timeline, RepairIntake repairs) {
        this.db = db;
        this.assets = assets;
        this.catalog = catalog;
        this.access = access;
        this.custody = custody;
        this.lookup = lookup;
        this.timeline = timeline;
        this.repairs = repairs;
    }

    @GetMapping("/assets/{assetId}/assignments")
    List<Assignment> assignments(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return db.sql("""
                select id, member_id, department_id, assignee_name, assigned_at, due_back_on, returned_at, note,
                    return_condition::text as return_condition, return_note
                from asset_assignment where asset_id = ? and workspace_id = ? order by assigned_at desc""")
                .params(assetId, workspaceId).query(Assignment.class).list();
    }

    @PostMapping("/assets/{assetId}/assignments") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public void checkOut(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody CheckOut body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        if ((body.memberId() == null) == (body.departmentId() == null)) {
            throw Errors.badRequest("Give either memberId or departmentId");
        }
        lookup.department(workspaceId, body.departmentId());
        var name = body.memberId() != null
                ? db.sql("""
                        select u.display_name from workspace_member m join users u on u.id = m.user_id
                        where m.id = ? and m.workspace_id = ? and not m.suspended""")
                        .params(body.memberId(), workspaceId).query(String.class).optional()
                        .orElseThrow(() -> Errors.badRequest("Unknown or suspended employee"))
                : db.sql("select name from department where id = ?").param(body.departmentId())
                        .query(String.class).single();
        if (custody.custodian(assetId) != null) throw Errors.conflict("It is already assigned. Check it in first.");
        db.sql("""
                insert into asset_assignment (asset_id, workspace_id, member_id, department_id, assigned_by_id,
                    assignee_name, due_back_on, note) values (?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(assetId, workspaceId, body.memberId(), body.departmentId(), user.id(), name,
                        body.dueBackOn(), body.note())
                .update();
        asset.checkedOut();
        timeline.add(asset, user.id(), "assignment.started", "Assigned to " + name, null);
    }

    @PostMapping("/assets/{assetId}/assignments/return") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void checkIn(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody CheckIn body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var name = custody.custodian(assetId);
        if (name == null) throw Errors.conflict("It is not assigned");
        db.sql("""
                update asset_assignment set returned_at = now(), return_condition = cast(? as asset_condition),
                    return_note = ? where asset_id = ? and returned_at is null""")
                .params(body.condition().name(), body.note(), assetId).update();
        asset.checkedIn(body.condition());
        timeline.add(asset, user.id(), "assignment.returned",
                "Returned by " + name + " in " + body.condition() + " condition", null);
    }

    @GetMapping("/movements")
    List<Movement> pendingMovements(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql(MOVEMENTS + " and v.status = 'PENDING' order by v.moved_at")
                .param("workspaceId", workspaceId).query(Movement.class).list();
    }

    @GetMapping("/assets/{assetId}/movements")
    List<Movement> movements(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return db.sql(MOVEMENTS + " and v.asset_id = :assetId order by v.moved_at desc")
                .param("workspaceId", workspaceId).param("assetId", assetId).query(Movement.class).list();
    }

    /** Applied at once for those who can approve it, otherwise it waits. */
    @PostMapping("/assets/{assetId}/movements") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public Movement move(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody MoveRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        lookup.location(workspaceId, body.toLocationId());
        if (body.toLocationId().equals(asset.getLocationId())) throw Errors.badRequest("It is already there");
        if (access.require(user.id(), workspaceId).can(Permission.MANAGE_ASSETS)) {
            custody.moveNow(asset, body.toLocationId(), body.reason(), user.id());
        } else {
            // A second pending move for the asset hits a unique index and becomes 409.
            db.sql("""
                    insert into asset_movement (asset_id, workspace_id, from_location_id, to_location_id, reason,
                        moved_by_id, custodian_name, status) values (?, ?, ?, ?, ?, ?, ?, 'PENDING')""")
                    .params(assetId, workspaceId, asset.getLocationId(), body.toLocationId(), body.reason(),
                            user.id(), custody.custodian(assetId))
                    .update();
            timeline.add(asset, user.id(), "movement.requested", "Move requested", null);
        }
        return db.sql(MOVEMENTS + " and v.asset_id = :assetId order by v.moved_at desc limit 1")
                .param("workspaceId", workspaceId).param("assetId", assetId).query(Movement.class).single();
    }

    @PostMapping("/movements/{movementId}/decision") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void decide(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID movementId, @Valid @RequestBody Decision body) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        record Pending(UUID assetId, UUID toLocationId) {}
        var pending = db.sql("""
                update asset_movement set status = ?, decided_by_id = ?, decided_at = now()
                where id = ? and workspace_id = ? and status = 'PENDING' returning asset_id, to_location_id""")
                .params(body.approved() ? "APPROVED" : "REJECTED", user.id(), movementId, workspaceId)
                .query(Pending.class).optional()
                .orElseThrow(() -> Errors.notFound("No movement is waiting"));
        if (body.approved()) {
            var asset = assets.requireActive(user.id(), workspaceId, pending.assetId(), Permission.MANAGE_ASSETS);
            lookup.location(workspaceId, pending.toLocationId());
            custody.place(asset, pending.toLocationId(), user.id());
        }
    }

    /** What the signed-in person holds. Open to every member, including staff with no other access. */
    @GetMapping("/my-assets")
    List<MyAsset> mine(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId);
        return db.sql("""
                select a.id as asset_id, a.public_code, a.name, a.brand, a.model, a.serial_number,
                    l.name as location, s.due_back_on
                from asset_assignment s join asset a on a.id = s.asset_id
                    join workspace_member m on m.id = s.member_id
                    left join location l on l.id = a.location_id
                where s.returned_at is null and s.workspace_id = ? and a.workspace_id = s.workspace_id
                    and m.user_id = ? order by a.name""")
                .params(workspaceId, user.id()).query(MyAsset.class).list();
    }

    @PostMapping("/my-assets/{assetId}/damage") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public void reportDamage(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody Damage body) {
        if (mine(user, workspaceId).stream().noneMatch(a -> a.assetId().equals(assetId))) {
            throw Errors.notFound("Asset not found");
        }
        var asset = catalog.find(assetId).orElseThrow();
        asset.damaged();
        repairs.report(asset, user.id(), body.issue(), body.description());
    }
}
