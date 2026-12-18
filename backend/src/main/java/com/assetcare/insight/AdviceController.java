package com.assetcare.insight;

import com.assetcare.asset.AssetAccess;
import com.assetcare.inspection.InspectionRecords;
import com.assetcare.repair.RepairRecords;
import com.assetcare.security.AuthUser;
import com.assetcare.warranty.WarrantyRecords;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Rule-based guidance from recorded data. Every answer says what it was worked out from. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class AdviceController {
    record Assumptions(
            @NotNull @Pattern(regexp = "[A-Z]{3}") String currency,
            @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal repairCost,
            @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal replacementCost,
            /** How long the asset is expected to last once repaired. */
            @NotNull @DecimalMin("0.1") @Digits(integer = 3, fraction = 1) BigDecimal yearsIfRepaired,
            @NotNull @DecimalMin("0.1") @Digits(integer = 3, fraction = 1) BigDecimal replacementYears,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal furtherRepairs,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal yearlyUpkeepRepaired,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal yearlyUpkeepReplacement,
            /** What the old asset would fetch if replaced. */
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal resaleIfReplaced,
            @Positive @Digits(integer = 12, fraction = 2) BigDecimal currentValue) {}

    record Scenario(String name, BigDecimal upFront, BigDecimal years, BigDecimal costPerYear) {}

    record Advice(String currency, BigDecimal spentSoFar, BigDecimal ageYears, String ageFrom,
            BigDecimal repairToReplacement, BigDecimal repairToCurrentValue, List<Scenario> scenarios,
            String lowerCostPerYear, String warranty, List<String> method) {}

    record Point(LocalDate on, String condition) {}

    record Condition(String current, String trend, List<Point> history, String latestDefects,
            long repairsInLastYear, List<String> notes) {}

    record Line(String assetName, UUID assetId, String detail) {}

    record Insight(String title, String rule, List<Line> assets) {}

    private static final List<String> GRADES =
            List.of("NON_FUNCTIONAL", "DAMAGED", "POOR", "FAIR", "GOOD", "EXCELLENT", "NEW");

    private final JdbcClient db;
    private final AssetAccess assets;
    private final AccessService access;
    private final WarrantyRecords warranties;
    private final InspectionRecords inspections;
    private final RepairRecords repairs;

    AdviceController(JdbcClient db, AssetAccess assets, AccessService access, WarrantyRecords warranties,
            InspectionRecords inspections, RepairRecords repairs) {
        this.db = db;
        this.assets = assets;
        this.access = access;
        this.warranties = warranties;
        this.inspections = inspections;
        this.repairs = repairs;
    }

    @PostMapping("/assets/{assetId}/repair-or-replace")
    Advice compare(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody Assumptions a) {
        var asset = assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        var spent = db.sql("""
                select coalesce(sum(amount), 0) from cost_line
                where asset_id = ? and workspace_id = ? and currency = ? and not estimate""")
                .params(assetId, workspaceId, a.currency()).query(BigDecimal.class).single();
        var bought = db.sql("select min(purchased_on) from purchase where asset_id = ? and workspace_id = ?")
                .params(assetId, workspaceId).query((row, n) -> row.getObject(1, LocalDate.class)).single();
        var since = bought != null ? bought : LocalDate.ofInstant(asset.getCreatedAt(), ZoneOffset.UTC);
        var age = BigDecimal.valueOf(ChronoUnit.DAYS.between(since, LocalDate.now(ZoneOffset.UTC)))
                .divide(BigDecimal.valueOf(365), 1, RoundingMode.HALF_UP);

        var repairUpFront = a.repairCost().add(zero(a.furtherRepairs()));
        var replaceUpFront = a.replacementCost().subtract(zero(a.resaleIfReplaced()));
        var repair = new Scenario("REPAIR", repairUpFront, a.yearsIfRepaired(),
                Comparison.yearly(repairUpFront, a.yearsIfRepaired(), zero(a.yearlyUpkeepRepaired())));
        var replace = new Scenario("REPLACE", replaceUpFront, a.replacementYears(),
                Comparison.yearly(replaceUpFront, a.replacementYears(), zero(a.yearlyUpkeepReplacement())));
        var order = repair.costPerYear().compareTo(replace.costPerYear());
        var covered = warranties.visible(assetId, workspaceId).stream().filter(w -> w.state().equals("ACTIVE"))
                .map(w -> w.name()).toList();
        var warranty = covered.isEmpty() ? "No active warranty is recorded."
                : "Check before paying: these warranties are active and may cover the fault: "
                        + String.join(", ", covered);
        return new Advice(a.currency(), spent, age, bought != null ? "purchase date" : "registration date",
                Comparison.ratio(a.repairCost(), a.replacementCost()),
                Comparison.ratio(a.repairCost(), a.currentValue()), List.of(repair, replace),
                order == 0 ? "EQUAL" : order < 0 ? "REPAIR" : "REPLACE", warranty,
                List.of("Cost per year = up-front cost / expected years + yearly upkeep.",
                        "Repair up-front cost = this repair + expected further repairs.",
                        "Replacement up-front cost = new price - resale of the old asset.",
                        "Money already spent is shown for context and does not affect the comparison.",
                        "Your assumptions drive the result. It is not a guarantee of any financial outcome."));
    }

    @GetMapping("/assets/{assetId}/condition")
    Condition condition(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        var asset = assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        var checks = inspections.visible(assetId, workspaceId);
        var history = checks.stream()
                .map(i -> new Point(LocalDate.ofInstant(i.inspectedAt(), ZoneOffset.UTC), i.condition().name()))
                .toList();
        var yearAgo = LocalDate.now(ZoneOffset.UTC).minusYears(1);
        var recent = repairs.visible(assetId, workspaceId).stream()
                .filter(r -> LocalDate.ofInstant(r.reportedAt(), ZoneOffset.UTC).isAfter(yearAgo))
                .count();
        var trend = "NOT_ENOUGH_DATA";
        if (history.size() > 1) {
            var change = GRADES.indexOf(history.getLast().condition())
                    - GRADES.indexOf(history.get(history.size() - 2).condition());
            trend = change > 0 ? "IMPROVING" : change < 0 ? "DECLINING" : "STABLE";
        }
        var notes = new ArrayList<String>();
        if (history.isEmpty()) notes.add("Never inspected.");
        else if (history.getLast().on().isBefore(yearAgo)) notes.add("Not inspected for over a year.");
        if (recent > 1) notes.add("Repaired " + recent + " times in the last year.");
        notes.add("Based on owners' inspections and repair records, not an independent assessment.");
        return new Condition(asset.getCondition() == null ? null : asset.getCondition().name(), trend, history,
                checks.isEmpty() ? null : checks.getLast().defects(), recent, notes);
    }

    @GetMapping("/insights")
    List<Insight> insights(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return List.of(
                insight(workspaceId, "Most expensive to maintain",
                        "Highest completed maintenance spend, per currency", """
                        select a.name as asset_name, a.id as asset_id, x.currency || ' ' || sum(x.amount) as detail
                        from cost_line x join asset a on a.id = x.asset_id
                        where x.workspace_id = :ws and a.workspace_id = :ws and a.archived_at is null
                            and x.kind = 'MAINTENANCE'
                        group by a.id, a.name, x.currency order by x.currency, sum(x.amount) desc limit 10"""),
                insight(workspaceId, "Repeated repairs", "Two or more repairs reported in the last 12 months", """
                        select a.name as asset_name, a.id as asset_id, count(*) || ' repairs' as detail
                        from repair r join asset a on a.id = r.asset_id
                        where r.workspace_id = :ws and a.workspace_id = :ws and a.archived_at is null
                            and r.status <> 'CANCELLED' and r.created_at > now() - interval '12 months'
                        group by a.id, a.name having count(*) > 1 order by count(*) desc"""),
                insight(workspaceId, "High repair spend", "Completed repairs cost over half the purchase price", """
                        select a.name as asset_name, a.id as asset_id, x.currency || ' '
                            || sum(x.amount) filter (where x.kind = 'REPAIR') || ' on repairs, bought for '
                            || sum(x.amount) filter (where x.kind = 'PURCHASE') as detail
                        from cost_line x join asset a on a.id = x.asset_id
                        where x.workspace_id = :ws and a.workspace_id = :ws and a.archived_at is null
                            and not x.estimate
                        group by a.id, a.name, x.currency
                        having sum(x.amount) filter (where x.kind = 'REPAIR')
                            > sum(x.amount) filter (where x.kind = 'PURCHASE') / 2"""),
                insight(workspaceId, "No proof of purchase", "No receipt or invoice is attached", """
                        select a.name as asset_name, a.id as asset_id, 'Add a receipt or invoice' as detail
                        from asset a where a.workspace_id = :ws and a.archived_at is null and not exists (
                            select 1 from document d where d.asset_id = a.id and d.workspace_id = :ws
                                and d.deleted_at is null and d.type in ('RECEIPT', 'INVOICE'))
                        order by a.name"""),
                insight(workspaceId, "Maintenance coming up", "Dated plans due in the next 90 days or overdue", """
                        select a.name as asset_name, a.id as asset_id, p.next_due_on || ': ' || p.title as detail
                        from maintenance_plan p join asset a on a.id = p.asset_id
                        where p.workspace_id = :ws and a.workspace_id = :ws and a.archived_at is null and p.active
                            and p.next_due_on <= current_date + 90 order by p.next_due_on"""));
    }

    private Insight insight(UUID workspaceId, String title, String rule, String sql) {
        return new Insight(title, rule, db.sql(sql).param("ws", workspaceId).query(Line.class).list());
    }

    private static BigDecimal zero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
