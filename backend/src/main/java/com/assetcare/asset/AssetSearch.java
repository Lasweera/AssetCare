package com.assetcare.asset;

import com.assetcare.common.Errors;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The filters that look at other records. Each narrows the set of asset ids. */
@Component
class AssetSearch {
    record Related(UUID locationId, UUID memberId, String warranty, String maintenance, LocalDate purchasedFrom,
            LocalDate purchasedTo, BigDecimal priceMin, BigDecimal priceMax) {}

    private final JdbcClient db;

    AssetSearch(JdbcClient db) {
        this.db = db;
    }

    /** Null if none of these filters is set. */
    List<UUID> matching(UUID workspaceId, Related f) {
        var where = new ArrayList<String>();
        var params = new LinkedHashMap<String, Object>();
        params.put("ws", workspaceId);
        if (f.locationId() != null) {
            where.add("a.location_id = :location");
            params.put("location", f.locationId());
        }
        if (f.memberId() != null) {
            where.add("exists (select 1 from asset_assignment s where s.asset_id = a.id and s.workspace_id = :ws "
                    + "and s.returned_at is null and s.member_id = :member)");
            params.put("member", f.memberId());
        }
        if (f.warranty() != null) {
            var any = "select 1 from warranty w where w.asset_id = a.id and w.workspace_id = :ws";
            where.add(switch (f.warranty()) {
                case "active" -> "exists (" + any + " and w.ends_on >= current_date)";
                case "expiring" -> "exists (" + any + " and w.ends_on between current_date and current_date + 30)";
                case "expired" -> "exists (" + any + ") and not exists (" + any
                        + " and (w.ends_on is null or w.ends_on >= current_date))";
                case "none" -> "not exists (" + any + ")";
                default -> throw Errors.badRequest("warranty must be active, expiring, expired or none");
            });
        }
        if (f.maintenance() != null) {
            var any = "select 1 from maintenance_plan p where p.asset_id = a.id and p.workspace_id = :ws and p.active";
            where.add(switch (f.maintenance()) {
                case "overdue" -> "exists (" + any + " and p.next_due_on < current_date)";
                case "due" -> "exists (" + any + " and p.next_due_on between current_date and current_date + 30)";
                case "scheduled" -> "exists (" + any + ")";
                case "none" -> "not exists (" + any + ")";
                default -> throw Errors.badRequest("maintenance must be overdue, due, scheduled or none");
            });
        }
        var purchase = new ArrayList<String>();
        if (f.purchasedFrom() != null) {
            purchase.add("x.purchased_on >= :from");
            params.put("from", f.purchasedFrom());
        }
        if (f.purchasedTo() != null) {
            purchase.add("x.purchased_on <= :to");
            params.put("to", f.purchasedTo());
        }
        // The value of an asset is what was paid for it; no market value is known.
        if (f.priceMin() != null) {
            purchase.add("x.price >= :min");
            params.put("min", f.priceMin());
        }
        if (f.priceMax() != null) {
            purchase.add("x.price <= :max");
            params.put("max", f.priceMax());
        }
        if (!purchase.isEmpty()) {
            where.add("exists (select 1 from purchase x where x.asset_id = a.id and x.workspace_id = :ws and "
                    + String.join(" and ", purchase) + ")");
        }
        if (where.isEmpty()) return null;
        return db.sql("select a.id from asset a where a.workspace_id = :ws and " + String.join(" and ", where))
                .params(params).query(UUID.class).list();
    }
}
