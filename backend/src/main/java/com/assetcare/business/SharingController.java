package com.assetcare.business;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.MemberRole;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Who may see which assets, and the workspace's own status names. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class SharingController {
    record Share(@NotNull UUID assetId, boolean canWrite) {}

    record MemberAccess(UUID limitLocationId, UUID limitDepartmentId, @NotNull List<@Valid @NotNull Share> shares) {}

    record SharedAsset(UUID assetId, String publicCode, String name, String brand, String model, boolean canWrite) {}

    record StatusRequest(@NotBlank @Size(max = 40) String name,
            @NotNull @Pattern(regexp = "ACTIVE|IN_USE|AVAILABLE|UNDER_MAINTENANCE|UNDER_REPAIR|DAMAGED|LOST|STOLEN|SOLD|DISPOSED")
            String base) {
        StatusRequest { name = Text.clean(name); }
    }

    record CustomStatus(UUID id, String name, String base) {}

    private record Member(UUID userId, String role) {}

    private final JdbcClient db;
    private final AccessService access;
    private final AuditLogRepository audit;

    SharingController(JdbcClient db, AccessService access, AuditLogRepository audit) {
        this.db = db;
        this.access = access;
        this.audit = audit;
    }

    /** What has been opened to the signed-in person. Needs membership alone. */
    @GetMapping("/shared-assets")
    List<SharedAsset> shared(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId);
        return db.sql("""
                select a.id as asset_id, a.public_code, a.name, a.brand, a.model, bool_or(g.can_write) as can_write
                from asset a join (
                    select s.asset_id, s.can_write from asset_share s where s.workspace_id = :w and s.user_id = :u
                    union all
                    select x.id, true from workspace_member m join asset x on x.workspace_id = m.workspace_id
                    where m.workspace_id = :w and m.user_id = :u and m.role = 'MANAGER'
                        and (x.location_id = m.limit_location_id or exists (
                            select 1 from asset_assignment h left join workspace_member p on p.id = h.member_id
                            where h.asset_id = x.id and h.returned_at is null
                                and coalesce(h.department_id, p.department_id) = m.limit_department_id))
                ) g on g.asset_id = a.id
                where a.workspace_id = :w and a.archived_at is null
                group by a.id order by a.name""")
                .param("w", workspaceId).param("u", user.id()).query(SharedAsset.class).list();
    }

    @GetMapping("/members/{memberId}/access")
    MemberAccess access(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID memberId) {
        var member = manageable(user.id(), workspaceId, memberId);
        var shares = db.sql("select asset_id, can_write from asset_share where workspace_id = ? and user_id = ?")
                .params(workspaceId, member.userId()).query(Share.class).list();
        return db.sql("select limit_location_id, limit_department_id from workspace_member where id = ?")
                .param(memberId)
                .query((row, i) -> new MemberAccess(row.getObject(1, UUID.class), row.getObject(2, UUID.class), shares))
                .single();
    }

    @PutMapping("/members/{memberId}/access") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void setAccess(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID memberId, @Valid @RequestBody MemberAccess body) {
        var member = manageable(user.id(), workspaceId, memberId);
        var limited = body.limitLocationId() != null || body.limitDepartmentId() != null;
        // Anyone else with full access would keep it whatever was ticked here.
        if (!member.role().equals("MANAGER") && !member.role().equals("STAFF")) {
            throw Errors.badRequest("Only managers and limited members can be restricted");
        }
        if (limited && !member.role().equals("MANAGER")) throw Errors.badRequest("Only a manager can be limited");
        owned("location", body.limitLocationId(), workspaceId);
        owned("department", body.limitDepartmentId(), workspaceId);
        db.sql("update workspace_member set limit_location_id = ?, limit_department_id = ? where id = ?")
                .params(body.limitLocationId(), body.limitDepartmentId(), memberId).update();
        db.sql("delete from asset_share where workspace_id = ? and user_id = ?")
                .params(workspaceId, member.userId()).update();
        for (var share : body.shares()) {
            if (db.sql("""
                    insert into asset_share (workspace_id, user_id, asset_id, can_write)
                    select ?, ?, id, ? from asset where id = ? and workspace_id = ?
                    on conflict do nothing""")
                    .params(workspaceId, member.userId(), share.canWrite(), share.assetId(), workspaceId)
                    .update() == 0) {
                throw Errors.badRequest("Unknown asset");
            }
        }
        audit.save(AuditLog.of("member.access_changed", user.id()).workspace(workspaceId).target(memberId));
    }

    @GetMapping("/statuses")
    List<CustomStatus> statuses(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId);
        return db.sql("select id, name, base::text as base from workspace_status where workspace_id = ? order by name")
                .param(workspaceId).query(CustomStatus.class).list();
    }

    /** A repeated name hits the unique index and becomes 409. */
    @PostMapping("/statuses") @ResponseStatus(HttpStatus.CREATED)
    CustomStatus addStatus(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody StatusRequest body) {
        access.require(user.id(), workspaceId, Permission.UPDATE_WORKSPACE);
        return db.sql("""
                insert into workspace_status (workspace_id, name, base) values (?, ?, ?::asset_status)
                returning id, name, base::text as base""")
                .params(workspaceId, body.name(), body.base()).query(CustomStatus.class).single();
    }

    @DeleteMapping("/statuses/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void removeStatus(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID id) {
        access.require(user.id(), workspaceId, Permission.UPDATE_WORKSPACE);
        db.sql("""
                update asset set status_label = null where workspace_id = ? and status_label =
                    (select name from workspace_status where id = ? and workspace_id = ?)""")
                .params(workspaceId, id, workspaceId).update();
        if (db.sql("delete from workspace_status where id = ? and workspace_id = ?").params(id, workspaceId)
                .update() == 0) {
            throw Errors.notFound("Status not found");
        }
    }

    /** The member must be in this workspace and below the person changing them. */
    private Member manageable(UUID userId, UUID workspaceId, UUID memberId) {
        var actor = access.require(userId, workspaceId, Permission.MANAGE_MEMBERS);
        var member = db.sql("""
                select user_id, role::text as role from workspace_member where id = ? and workspace_id = ?""")
                .params(memberId, workspaceId).query(Member.class).optional()
                .orElseThrow(() -> Errors.notFound("Member not found"));
        if (!actor.outranks(MemberRole.valueOf(member.role()))) {
            throw Errors.forbidden("You can only manage roles below your own");
        }
        return member;
    }

    private void owned(String table, UUID id, UUID workspaceId) {
        if (id != null && db.sql("select count(*) from " + table + " where id = ? and workspace_id = ?")
                .params(id, workspaceId).query(Long.class).single() == 0) {
            throw Errors.badRequest("Unknown " + table);
        }
    }
}
