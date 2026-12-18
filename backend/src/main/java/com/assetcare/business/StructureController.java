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
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

/** Organisation profile, locations, departments and employee records. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class StructureController {
    record Profile(
            @Size(max = 120) String industry,
            @Email @Size(max = 254) String contactEmail,
            @Size(max = 40) String contactPhone,
            @Size(max = 500) String address) {
        Profile {
            industry = Text.clean(industry);
            contactEmail = Text.clean(contactEmail);
            contactPhone = Text.clean(contactPhone);
            address = Text.clean(address);
        }
    }

    record LocationRequest(@NotBlank @Size(max = 120) String name, @Size(max = 500) String address) {
        LocationRequest {
            name = Text.clean(name);
            address = Text.clean(address);
        }
    }

    record DepartmentRequest(@NotBlank @Size(max = 120) String name, Kind kind) {
        DepartmentRequest {
            name = Text.clean(name);
            kind = kind == null ? Kind.DEPARTMENT : kind;
        }
    }

    enum Kind { DEPARTMENT, TEAM, PROJECT }

    record EmployeeRequest(UUID departmentId, UUID locationId, @Size(max = 120) String jobTitle,
            @NotNull Boolean suspended) {
        EmployeeRequest { jobTitle = Text.clean(jobTitle); }
    }

    record Location(UUID id, String name, String address) {}

    record Department(UUID id, String name, String kind) {}

    record Employee(UUID memberId, String displayName, String email, String role, String jobTitle,
            UUID departmentId, UUID locationId, boolean suspended, int assignedAssets) {}

    private final JdbcClient db;
    private final AccessService access;
    private final Lookup lookup;
    private final AuditLogRepository audit;

    StructureController(JdbcClient db, AccessService access, Lookup lookup, AuditLogRepository audit) {
        this.db = db;
        this.access = access;
        this.lookup = lookup;
        this.audit = audit;
    }

    @GetMapping("/profile")
    Profile profile(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId);
        return db.sql("select industry, contact_email, contact_phone, address from workspace where id = ?")
                .param(workspaceId).query(Profile.class).single();
    }

    @PutMapping("/profile") @Transactional
    public Profile saveProfile(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody Profile body) {
        access.require(user.id(), workspaceId, Permission.UPDATE_WORKSPACE);
        db.sql("""
                update workspace set industry = ?, contact_email = ?, contact_phone = ?, address = ?,
                    updated_at = now() where id = ?""")
                .params(body.industry(), body.contactEmail(), body.contactPhone(), body.address(), workspaceId)
                .update();
        return body;
    }

    @GetMapping("/locations")
    List<Location> locations(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql("select id, name, address from location where workspace_id = ? and archived_at is null order by name")
                .param(workspaceId).query(Location.class).list();
    }

    @PostMapping("/locations") @ResponseStatus(HttpStatus.CREATED)
    Location addLocation(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody LocationRequest body) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        return db.sql("insert into location (workspace_id, name, address) values (?, ?, ?) returning id, name, address")
                .params(workspaceId, body.name(), body.address()).query(Location.class).single();
    }

    @PutMapping("/locations/{id}")
    Location editLocation(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID id, @Valid @RequestBody LocationRequest body) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        return db.sql("""
                update location set name = ?, address = ?
                where id = ? and workspace_id = ? and archived_at is null returning id, name, address""")
                .params(body.name(), body.address(), id, workspaceId).query(Location.class).optional()
                .orElseThrow(() -> Errors.notFound("Location not found"));
    }

    /** Hidden, not deleted: movement and audit history still refer to it. */
    @DeleteMapping("/locations/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void removeLocation(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID id) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        lookup.location(workspaceId, id);
        if (db.sql("select count(*) from asset where location_id = ? and archived_at is null")
                .param(id).query(Integer.class).single() > 0) {
            throw Errors.conflict("Move the assets out of this location first");
        }
        db.sql("update location set archived_at = now() where id = ?").param(id).update();
    }

    @GetMapping("/departments")
    List<Department> departments(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql("""
                select id, name, kind from department
                where workspace_id = ? and archived_at is null order by kind, name""")
                .param(workspaceId).query(Department.class).list();
    }

    @PostMapping("/departments") @ResponseStatus(HttpStatus.CREATED)
    Department addDepartment(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody DepartmentRequest body) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        return db.sql("insert into department (workspace_id, name, kind) values (?, ?, ?) returning id, name, kind")
                .params(workspaceId, body.name(), body.kind().name()).query(Department.class).single();
    }

    @DeleteMapping("/departments/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void removeDepartment(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID id) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        lookup.department(workspaceId, id);
        if (db.sql("select count(*) from asset_assignment where department_id = ? and returned_at is null")
                .param(id).query(Integer.class).single() > 0) {
            throw Errors.conflict("Check in its assets first");
        }
        db.sql("update department set archived_at = now() where id = ?").param(id).update();
    }

    @GetMapping("/employees")
    List<Employee> employees(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_MEMBERS);
        return db.sql("""
                select m.id as member_id, u.display_name, u.email, m.role::text as role, m.job_title,
                    m.department_id, m.location_id, m.suspended,
                    (select count(*) from asset_assignment a
                     where a.member_id = m.id and a.returned_at is null)::int as assigned_assets
                from workspace_member m join users u on u.id = m.user_id
                where m.workspace_id = ? order by u.display_name""")
                .param(workspaceId).query(Employee.class).list();
    }

    /** Suspending someone cuts off their access at once and keeps their history. */
    @PutMapping("/employees/{memberId}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void saveEmployee(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID memberId, @Valid @RequestBody EmployeeRequest body) {
        var actor = access.require(user.id(), workspaceId, Permission.MANAGE_MEMBERS);
        var role = db.sql("select role::text from workspace_member where id = ? and workspace_id = ?")
                .params(memberId, workspaceId).query(String.class).optional()
                .map(MemberRole::valueOf)
                .orElseThrow(() -> Errors.notFound("Employee not found"));
        if (body.suspended() && !actor.outranks(role)) {
            throw Errors.forbidden("You can only manage roles below your own");
        }
        lookup.department(workspaceId, body.departmentId());
        lookup.location(workspaceId, body.locationId());
        db.sql("""
                update workspace_member set department_id = ?, location_id = ?, job_title = ?, suspended = ?
                where id = ?""")
                .params(body.departmentId(), body.locationId(), body.jobTitle(), body.suspended(), memberId)
                .update();
        audit.save(AuditLog.of(body.suspended() ? "member.suspended" : "member.updated", user.id())
                .workspace(workspaceId).target(memberId));
    }
}
