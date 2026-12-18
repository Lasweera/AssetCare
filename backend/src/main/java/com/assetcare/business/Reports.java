package com.assetcare.business;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Tabular reports over one workspace's own records. Every query is bound to that workspace. */
@Component
class Reports {
    record Report(String title, List<String> columns, List<List<String>> rows) {}

    private record Definition(String title, String sql) {}

    private static final Map<String, Definition> ALL = new LinkedHashMap<>();

    private static void add(String key, String title, String sql) {
        ALL.put(key, new Definition(title, sql));
    }

    static {
        add("register", "Asset register", """
                select a.public_code as "ID", a.name as "Name", c.name as "Category", a.brand as "Brand",
                    a.model as "Model", a.serial_number as "Serial number", a.status::text as "Status",
                    a.condition::text as "Condition", l.name as "Location", s.assignee_name as "Assigned to"
                from asset a left join asset_category c on c.id = a.category_id
                    left join location l on l.id = a.location_id
                    left join asset_assignment s on s.asset_id = a.id and s.returned_at is null
                where a.workspace_id = :ws and a.archived_at is null order by a.name""");
        add("allocation", "Asset allocation", """
                select s.assignee_name as "Assigned to",
                    case when s.member_id is null then 'Department, team or project' else 'Employee' end as "Type",
                    a.public_code as "ID", a.name as "Asset", s.assigned_at::date as "Since",
                    s.due_back_on as "Due back"
                from asset_assignment s join asset a on a.id = s.asset_id
                where s.workspace_id = :ws and a.workspace_id = :ws and s.returned_at is null
                order by 1, a.name""");
        add("employee-assignments", "Employee asset assignments", """
                select s.assignee_name as "Employee", a.public_code as "ID", a.name as "Asset",
                    s.assigned_at::date as "Assigned", s.returned_at::date as "Returned",
                    s.return_condition::text as "Returned condition"
                from asset_assignment s join asset a on a.id = s.asset_id
                where s.workspace_id = :ws and s.member_id is not null order by 1, s.assigned_at""");
        add("movements", "Asset movements", """
                select v.moved_at::date as "Date", a.public_code as "ID", a.name as "Asset", f.name as "From",
                    t.name as "To", v.custodian_name as "Custodian", u.display_name as "Requested by",
                    d.display_name as "Decided by", v.status as "Status", v.reason as "Reason"
                from asset_movement v join asset a on a.id = v.asset_id
                    left join location f on f.id = v.from_location_id left join location t on t.id = v.to_location_id
                    left join users u on u.id = v.moved_by_id left join users d on d.id = v.decided_by_id
                where v.workspace_id = :ws order by v.moved_at""");
        add("maintenance", "Maintenance", """
                select coalesce(m.completed_at::date, m.scheduled_on) as "Date", a.public_code as "ID",
                    a.name as "Asset", m.title as "Work", m.status::text as "Status", m.provider_name as "Provider",
                    m.cost as "Cost", m.currency as "Currency"
                from maintenance_record m join asset a on a.id = m.asset_id
                where m.workspace_id = :ws order by 1""");
        add("repairs", "Repair expenses", """
                select r.created_at::date as "Reported", a.public_code as "ID", a.name as "Asset",
                    r.issue as "Issue", r.status::text as "Status", r.provider_name as "Provider",
                    r.labour_cost as "Labour", r.parts_cost as "Parts",
                    case when r.labour_cost is null and r.parts_cost is null then null
                         else coalesce(r.labour_cost, 0) + coalesce(r.parts_cost, 0) end as "Total",
                    r.currency as "Currency"
                from repair r join asset a on a.id = r.asset_id
                where r.workspace_id = :ws order by r.created_at""");
        add("warranties", "Warranties", """
                select a.public_code as "ID", a.name as "Asset", w.name as "Warranty", w.type::text as "Type",
                    w.provider as "Provider", w.starts_on as "Starts", w.ends_on as "Ends",
                    case when w.ends_on is null then 'UNKNOWN' when w.ends_on < current_date then 'EXPIRED'
                         else 'CURRENT' end as "State"
                from warranty w join asset a on a.id = w.asset_id
                where w.workspace_id = :ws and a.workspace_id = :ws order by w.ends_on""");
        add("condition", "Asset condition", """
                select a.public_code as "ID", a.name as "Asset", a.condition::text as "Condition",
                    a.status::text as "Status", i.inspected_at::date as "Last inspected", i.defects as "Defects"
                from asset a left join lateral (select inspected_at, defects from inspection
                        where asset_id = a.id and workspace_id = :ws order by inspected_at desc limit 1) i on true
                where a.workspace_id = :ws and a.archived_at is null order by a.name""");
        add("audits", "Asset audits", """
                select d.name as "Audit", d.created_at::date as "Started", d.status as "State",
                    a.public_code as "ID", a.name as "Asset", i.result as "Result", %s as "Discrepancy",
                    i.resolution as "Resolution"
                from asset_audit d join asset_audit_item i on i.audit_id = d.id join asset a on a.id = i.asset_id
                where d.workspace_id = :ws order by d.created_at, a.name""".formatted(AuditController.DISCREPANCY));
        // One row per asset and currency: amounts in different currencies are never added together.
        add("cost-of-ownership", "Cost of ownership", """
                select a.public_code as "ID", a.name as "Asset", c.currency as "Currency",
                    coalesce(sum(c.amount) filter (where c.kind = 'PURCHASE'), 0) as "Purchase",
                    coalesce(sum(c.amount) filter (where c.kind = 'MAINTENANCE'), 0) as "Maintenance",
                    coalesce(sum(c.amount) filter (where c.kind = 'REPAIR'), 0) as "Repairs",
                    coalesce(sum(c.amount) filter (where c.kind = 'OTHER'), 0) as "Other",
                    coalesce(-sum(c.amount) filter (where c.kind = 'RECOVERY'), 0) as "Recoveries",
                    sum(c.amount) as "Total"
                from cost_line c join asset a on a.id = c.asset_id
                where c.workspace_id = :ws and not c.estimate
                group by a.public_code, a.name, c.currency order by a.name, c.currency""");
    }

    private final JdbcClient db;

    Reports(JdbcClient db) {
        this.db = db;
    }

    static boolean exists(String key) {
        return ALL.containsKey(key);
    }

    static java.util.Set<String> keys() {
        return ALL.keySet();
    }

    Report run(String key, UUID workspaceId) {
        var definition = ALL.get(key);
        var columns = new ArrayList<String>();
        var rows = db.sql(definition.sql()).param("ws", workspaceId).query(results -> {
            var meta = results.getMetaData();
            for (var i = 1; i <= meta.getColumnCount(); i++) columns.add(meta.getColumnLabel(i));
            var found = new ArrayList<List<String>>();
            while (results.next()) found.add(row(results, columns.size()));
            return found;
        });
        return new Report(definition.title(), columns, List.copyOf(rows));
    }

    private static List<String> row(ResultSet results, int size) throws SQLException {
        var row = new ArrayList<String>(size);
        for (var i = 1; i <= size; i++) {
            var value = results.getString(i);
            row.add(value == null ? "" : value);
        }
        return row;
    }
}
