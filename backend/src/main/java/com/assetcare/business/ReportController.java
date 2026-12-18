package com.assetcare.business;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Csv;
import com.assetcare.common.Errors;
import com.assetcare.common.Pdf;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class ReportController {
    record Count(String name, int assets) {}

    record Spend(String currency, BigDecimal repairs, BigDecimal maintenance) {}

    record AuditProgress(UUID id, String name, String status, int total, int verified) {}

    record Dashboard(int totalAssets, int activeAssets, int underRepair, int unassigned, int upcomingMaintenance,
            int expiringWarranties, int pendingMovements, List<Count> byLocation, List<Count> byDepartment,
            List<Spend> spend, AuditProgress latestAudit) {}

    private final JdbcClient db;
    private final Reports reports;
    private final AccessService access;
    private final AuditLogRepository audit;

    ReportController(JdbcClient db, Reports reports, AccessService access, AuditLogRepository audit) {
        this.db = db;
        this.reports = reports;
        this.access = access;
        this.audit = audit;
    }

    /** "Upcoming" and "expiring" mean within 30 days, overdue maintenance included. */
    /** One transaction, so the figures agree and only one connection is used. */
    @GetMapping("/dashboard") @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Dashboard dashboard(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        record Totals(int total, int active, int underRepair, int unassigned) {}
        var totals = db.sql("""
                select count(*)::int as total,
                    (count(*) filter (where a.status in ('ACTIVE', 'IN_USE', 'AVAILABLE')))::int as active,
                    (count(*) filter (where a.status = 'UNDER_REPAIR'))::int as under_repair,
                    (count(*) filter (where not exists (select 1 from asset_assignment s
                        where s.asset_id = a.id and s.returned_at is null)))::int as unassigned
                from asset a where a.workspace_id = ? and a.archived_at is null""")
                .param(workspaceId).query(Totals.class).single();
        var upcoming = count("""
                select count(*) from maintenance_plan p join asset a on a.id = p.asset_id
                where a.workspace_id = :ws and p.workspace_id = :ws and a.archived_at is null and p.active
                    and p.next_due_on <= current_date + 30""", workspaceId);
        var expiring = count("""
                select count(*) from warranty w join asset a on a.id = w.asset_id
                where a.workspace_id = :ws and w.workspace_id = :ws and a.archived_at is null
                    and w.ends_on between current_date and current_date + 30""", workspaceId);
        var pending = count("select count(*) from asset_movement where workspace_id = :ws and status = 'PENDING'",
                workspaceId);
        var byLocation = db.sql("""
                select coalesce(l.name, 'No location') as name, count(*)::int as assets
                from asset a left join location l on l.id = a.location_id
                where a.workspace_id = ? and a.archived_at is null group by 1 order by 1""")
                .param(workspaceId).query(Count.class).list();
        // An asset counts towards the department it is assigned to, or that of the employee holding it.
        var byDepartment = db.sql("""
                select coalesce(d.name, 'No department') as name, count(*)::int as assets
                from asset a
                    left join asset_assignment s on s.asset_id = a.id and s.returned_at is null
                    left join workspace_member m on m.id = s.member_id
                    left join department d on d.id = coalesce(s.department_id, m.department_id)
                where a.workspace_id = ? and a.archived_at is null group by 1 order by 1""")
                .param(workspaceId).query(Count.class).list();
        var spend = db.sql("""
                select currency, coalesce(sum(amount) filter (where kind = 'REPAIR'), 0) as repairs,
                    coalesce(sum(amount) filter (where kind = 'MAINTENANCE'), 0) as maintenance
                from cost_line where workspace_id = :ws and not estimate and kind in ('REPAIR', 'MAINTENANCE')
                group by currency order by currency""")
                .param("ws", workspaceId).query(Spend.class).list();
        var latest = db.sql("""
                select d.id, d.name, d.status, count(i.id)::int as total,
                    (count(i.id) filter (where i.result = 'FOUND'))::int as verified
                from asset_audit d left join asset_audit_item i on i.audit_id = d.id
                where d.workspace_id = ? group by d.id order by d.created_at desc limit 1""")
                .param(workspaceId).query(AuditProgress.class).optional().orElse(null);
        return new Dashboard(totals.total(), totals.active(), totals.underRepair(), totals.unassigned(), upcoming,
                expiring, pending, byLocation, byDepartment, spend, latest);
    }

    @GetMapping("/reports")
    Object names(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return Reports.keys();
    }

    @GetMapping("/reports/{key}")
    ResponseEntity<Object> report(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable String key, @RequestParam(defaultValue = "json") String format) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        if (!Reports.exists(key)) throw Errors.notFound("No such report");
        var type = switch (format) {
            case "json" -> "application/json";
            case "csv" -> "text/csv;charset=UTF-8";
            case "pdf" -> "application/pdf";
            default -> throw Errors.badRequest("format must be json, csv or pdf");
        };
        var report = reports.run(key, workspaceId);
        if (format.equals("json")) return ResponseEntity.ok(report);
        Object body = format.equals("csv") ? Csv.table(report.columns(), report.rows()) : Pdf.render(lines(report));
        audit.save(AuditLog.of("report.exported", user.id()).workspace(workspaceId)
                .metadata(Map.of("report", key, "format", format)));
        var disposition = ContentDisposition.attachment().filename(key + "." + format).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, type)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(body);
    }

    /** Each row as labelled values, which stays readable however many columns there are. */
    private static List<Pdf.Line> lines(Reports.Report report) {
        var lines = new ArrayList<Pdf.Line>();
        lines.add(new Pdf.Line(report.title(), true, 16));
        lines.add(new Pdf.Line("Generated " + LocalDate.now(ZoneOffset.UTC) + ", " + report.rows().size()
                + " entries", false, 10));
        for (var row : report.rows()) {
            var values = new LinkedHashMap<String, String>();
            for (var i = 0; i < row.size(); i++) {
                if (!row.get(i).isEmpty()) values.put(report.columns().get(i), row.get(i));
            }
            lines.add(new Pdf.Line("", false, 4));
            lines.add(new Pdf.Line(String.join("  |  ",
                    values.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).toList()), false, 9));
        }
        return lines;
    }

    private int count(String sql, UUID workspaceId) {
        return db.sql(sql).param("ws", workspaceId).query(Integer.class).single();
    }
}
