package com.assetcare.business;

import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the home screens show, and the two lists that otherwise exist only asset by asset. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class HomeController {
    record Item(UUID assetId, String assetName, String detail) {}

    record Activity(UUID assetId, String assetName, String type, String summary, Instant occurredAt) {}

    record Cost(String currency, BigDecimal total) {}

    record Home(int activeWarranties, int overdueMaintenance, List<Item> approvals, List<Item> transfers,
            List<Activity> activity, List<Item> added, List<Item> updated, List<Item> frequent, List<Cost> ownershipCost) {}

    record WarrantyRow(UUID id, UUID assetId, String assetName, String name, String provider, String type,
            LocalDate endsOn, String state) {}

    record Provider(String email, String name, int jobs, int open, Instant lastInvited) {}

    private final JdbcClient db;
    private final AccessService access;

    HomeController(JdbcClient db, AccessService access) {
        this.db = db;
        this.access = access;
    }

    @GetMapping("/home") @Transactional(readOnly = true)
    Home home(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        var active = number("""
                select count(*) from warranty w join asset a on a.id = w.asset_id
                where a.workspace_id = :ws and w.workspace_id = :ws and a.archived_at is null
                    and w.ends_on >= current_date and coalesce(w.starts_on, current_date) <= current_date""", workspaceId);
        var overdue = number("""
                select count(*) from maintenance_plan p join asset a on a.id = p.asset_id
                where a.workspace_id = :ws and p.workspace_id = :ws and a.archived_at is null and p.active
                    and p.next_due_on < current_date""", workspaceId);
        var approvals = items("""
                select a.id as asset_id, a.name as asset_name, r.issue as detail
                from repair r join asset a on a.id = r.asset_id and a.workspace_id = r.workspace_id
                where r.workspace_id = :ws and r.status = 'AWAITING_APPROVAL' order by r.created_at limit 10""",
                workspaceId);
        var transfers = items("""
                select a.id as asset_id, a.name as asset_name, t.recipient_email as detail
                from ownership_transfer t join asset a on a.id = t.asset_id
                where t.from_workspace_id = :ws and t.status = 'PENDING' and t.expires_at > now()
                order by t.expires_at limit 10""", workspaceId);
        var activity = db.sql("""
                select a.id as asset_id, a.name as asset_name, e.type, e.summary, e.occurred_at
                from asset_event e join asset a on a.id = e.asset_id and a.workspace_id = e.workspace_id
                where e.workspace_id = :ws and a.archived_at is null order by e.occurred_at desc limit 8""")
                .param("ws", workspaceId).query(Activity.class).list();
        var added = items("""
                select id as asset_id, name as asset_name, brand as detail from asset
                where workspace_id = :ws and archived_at is null order by created_at desc limit 5""", workspaceId);
        var updated = items("""
                select id as asset_id, name as asset_name, brand as detail from asset
                where workspace_id = :ws and archived_at is null and updated_at > created_at
                order by updated_at desc limit 5""", workspaceId);
        // This person's own habits, not the workspace's.
        var frequent = db.sql("""
                select a.id as asset_id, a.name as asset_name, a.brand as detail
                from asset_view v join asset a on a.id = v.asset_id
                where v.user_id = :user and a.workspace_id = :ws and a.archived_at is null
                    and v.last_viewed_at > now() - interval '90 days'
                order by v.views desc, v.last_viewed_at desc limit 5""")
                .param("user", user.id()).param("ws", workspaceId).query(Item.class).list();
        var cost = db.sql("""
                select currency, sum(amount) as total from cost_line where workspace_id = :ws and not estimate
                group by currency order by currency""")
                .param("ws", workspaceId).query(Cost.class).list();
        return new Home(active, overdue, approvals, transfers, activity, added, updated, frequent, cost);
    }

    /** Every warranty the workspace can see, those ending soonest first. */
    @GetMapping("/warranties")
    List<WarrantyRow> warranties(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql("""
                select w.id, a.id as asset_id, a.name as asset_name, w.name, w.provider, w.type::text as type, w.ends_on,
                    case when w.starts_on > current_date then 'UPCOMING'
                        when w.ends_on is null then 'UNKNOWN_END'
                        when w.ends_on < current_date then 'EXPIRED' else 'ACTIVE' end as state
                from warranty w join asset a on a.id = w.asset_id
                where a.workspace_id = :ws and a.archived_at is null
                    and (w.workspace_id = :ws or exists (select 1 from asset_record_grant g
                        where g.asset_id = a.id and g.recipient_workspace_id = :ws
                            and g.source_workspace_id = w.workspace_id and g.category::text = 'WARRANTY'))
                order by (w.ends_on < current_date) nulls last, w.ends_on nulls last limit 500""")
                .param("ws", workspaceId).query(WarrantyRow.class).list();
    }

    /** The providers this workspace has invited to its repairs. */
    @GetMapping("/service-providers")
    List<Provider> providers(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql("""
                select i.provider_email as email, max(r.provider_name) as name, count(*)::int as jobs,
                    (count(*) filter (where r.status not in ('COMPLETED', 'REJECTED', 'CANCELLED')))::int as open,
                    max(i.created_at) as last_invited
                from service_invitation i join repair r on r.id = i.repair_id
                where r.workspace_id = :ws group by i.provider_email order by max(i.created_at) desc""")
                .param("ws", workspaceId).query(Provider.class).list();
    }

    private int number(String sql, UUID workspaceId) {
        return db.sql(sql).param("ws", workspaceId).query(Integer.class).single();
    }

    private List<Item> items(String sql, UUID workspaceId) {
        return db.sql(sql).param("ws", workspaceId).query(Item.class).list();
    }
}
