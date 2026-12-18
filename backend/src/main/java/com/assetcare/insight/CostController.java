package com.assetcare.insight;

import com.assetcare.asset.AssetAccess;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Other running costs, insurance details and total cost of ownership. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class CostController {
    enum Kind { INSURANCE, RENTAL, DOWNTIME, PARTS, OTHER, RECOVERY }

    record CostRequest(
            @NotNull Kind kind,
            @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull @Pattern(regexp = "[A-Z]{3}") String currency,
            @NotNull @PastOrPresent LocalDate incurredOn,
            @Size(max = 500) String note) {
        CostRequest { note = Text.clean(note); }
    }

    record Cost(UUID id, String kind, BigDecimal amount, String currency, LocalDate incurredOn, String note) {}

    record Insurance(
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal replacementValue,
            @Pattern(regexp = "[A-Z]{3}") String currency,
            @Size(max = 160) String insurer,
            @Size(max = 80) String policyNumber,
            LocalDate insuredUntil) {
        Insurance {
            insurer = Text.clean(insurer);
            policyNumber = Text.clean(policyNumber);
        }
    }

    /** total is actual spending less recoveries. estimatedRepairs is not part of it. */
    record Total(String label, String currency, BigDecimal purchase, BigDecimal maintenance, BigDecimal repair,
            BigDecimal other, BigDecimal recoveries, BigDecimal total, BigDecimal estimatedRepairs) {}

    private static final Map<String, String> GROUPS = Map.of(
            "asset", "a.name || ' (' || a.public_code || ')'",
            "category", "coalesce(c.name, 'Uncategorised')",
            "location", "coalesce(l.name, 'No location')",
            "department", "coalesce(d.name, 'No department')",
            "month", "to_char(x.occurred_on, 'YYYY-MM')");

    private final JdbcClient db;
    private final AccessService access;
    private final AssetAccess assets;

    CostController(JdbcClient db, AccessService access, AssetAccess assets) {
        this.db = db;
        this.access = access;
        this.assets = assets;
    }

    /** Location and department are where the asset is now, not where it was when the money was spent. */
    @GetMapping("/analytics/costs")
    List<Total> totals(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @RequestParam(defaultValue = "asset") String by) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        var group = GROUPS.get(by);
        if (group == null) throw Errors.badRequest("by must be one of " + GROUPS.keySet());
        var order = by.equals("month") ? "1, 2" : "2, total desc, 1";
        return db.sql("""
                select %s as label, x.currency,
                    coalesce(sum(x.amount) filter (where x.kind = 'PURCHASE'), 0) as purchase,
                    coalesce(sum(x.amount) filter (where x.kind = 'MAINTENANCE'), 0) as maintenance,
                    coalesce(sum(x.amount) filter (where x.kind = 'REPAIR' and not x.estimate), 0) as repair,
                    coalesce(sum(x.amount) filter (where x.kind = 'OTHER'), 0) as other,
                    coalesce(-sum(x.amount) filter (where x.kind = 'RECOVERY'), 0) as recoveries,
                    coalesce(sum(x.amount) filter (where not x.estimate), 0) as total,
                    coalesce(sum(x.amount) filter (where x.estimate), 0) as estimated_repairs
                from cost_line x join asset a on a.id = x.asset_id
                    left join asset_category c on c.id = a.category_id
                    left join location l on l.id = a.location_id and l.workspace_id = x.workspace_id
                    left join asset_assignment s on s.asset_id = a.id and s.returned_at is null
                        and s.workspace_id = x.workspace_id
                    left join workspace_member m on m.id = s.member_id
                    left join department d on d.id = coalesce(s.department_id, m.department_id)
                where x.workspace_id = ? group by 1, 2 order by %s""".formatted(group, order))
                .param(workspaceId).query(Total.class).list();
    }

    @GetMapping("/assets/{assetId}/costs")
    List<Cost> costs(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return db.sql("""
                select id, kind, amount, currency, incurred_on, note from asset_cost
                where asset_id = ? and workspace_id = ? and voided_at is null order by incurred_on""")
                .params(assetId, workspaceId).query(Cost.class).list();
    }

    @PostMapping("/assets/{assetId}/costs") @ResponseStatus(HttpStatus.CREATED)
    Cost addCost(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody CostRequest body) {
        assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        return db.sql("""
                insert into asset_cost (asset_id, workspace_id, kind, amount, currency, incurred_on, note,
                    created_by_id) values (?, ?, ?, ?, ?, ?, ?, ?)
                returning id, kind, amount, currency, incurred_on, note""")
                .params(assetId, workspaceId, body.kind().name(), body.amount(), body.currency(), body.incurredOn(),
                        body.note(), user.id())
                .query(Cost.class).single();
    }

    /** A wrong entry is struck out, not erased. */
    @DeleteMapping("/assets/{assetId}/costs/{costId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void voidCost(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID costId) {
        assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var changed = db.sql("""
                update asset_cost set voided_at = now()
                where id = ? and asset_id = ? and workspace_id = ? and voided_at is null""")
                .params(costId, assetId, workspaceId).update();
        if (changed == 0) throw Errors.notFound("Cost not found");
    }

    @GetMapping("/assets/{assetId}/insurance")
    Insurance insurance(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return db.sql("""
                select replacement_value, currency, insurer, policy_number, insured_until
                from asset_insurance where asset_id = ? and workspace_id = ?""")
                .params(assetId, workspaceId).query(Insurance.class).optional()
                .orElse(new Insurance(null, null, null, null, null));
    }

    @PutMapping("/assets/{assetId}/insurance")
    Insurance saveInsurance(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody Insurance body) {
        assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        if (body.replacementValue() != null && body.currency() == null) {
            throw Errors.badRequest("A value needs a currency");
        }
        db.sql("""
                insert into asset_insurance (asset_id, workspace_id, replacement_value, currency, insurer,
                    policy_number, insured_until) values (?, ?, ?, ?, ?, ?, ?)
                on conflict (asset_id, workspace_id) do update set replacement_value = excluded.replacement_value,
                    currency = excluded.currency, insurer = excluded.insurer,
                    policy_number = excluded.policy_number, insured_until = excluded.insured_until,
                    updated_at = now()""")
                .params(assetId, workspaceId, body.replacementValue(), body.currency(), body.insurer(),
                        body.policyNumber(), body.insuredUntil())
                .update();
        return body;
    }
}
