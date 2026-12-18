package com.assetcare.maintenance;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.Timeline;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class MaintenanceController {
    record PlanRequest(
            @NotBlank @Size(max = 160) String title,
            @NotNull ScheduleKind kind,
            @Min(1) @Max(36500) Integer intervalDays,
            @Size(max = 40) String usageUnit,
            @Positive @Digits(integer = 12, fraction = 2) BigDecimal usageInterval,
            LocalDate nextDueOn,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal nextDueUsage,
            Boolean active,
            /** MAINTENANCE (default) or INSPECTION. */
            @jakarta.validation.constraints.Pattern(regexp = "MAINTENANCE|INSPECTION") String purpose) {
        PlanRequest {
            title = Text.clean(title);
            usageUnit = normalise(usageUnit);
        }
    }

    /** What was, or will be, done. */
    record Work(
            @Size(max = 4000) String description,
            @PastOrPresent Instant completedAt,
            UUID assigneeId,
            @Size(max = 160) String providerName,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal cost,
            @Pattern(regexp = "[A-Z]{3}") String currency,
            @Size(max = 2000) String partsUsed,
            @Size(max = 4000) String notes,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal usageValue) {
        Work {
            description = Text.clean(description);
            providerName = Text.clean(providerName);
            partsUsed = Text.clean(partsUsed);
            notes = Text.clean(notes);
        }
    }

    record RecordRequest(
            @NotBlank @Size(max = 160) String title,
            @NotNull MaintenanceStatus status,
            LocalDate scheduledOn,
            @NotNull @Valid Work work,
            Integer version) {
        RecordRequest { title = Text.clean(title); }
    }

    record ReadingRequest(
            @NotBlank @Size(max = 40) String unit,
            @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal value,
            @PastOrPresent Instant readAt) {
        ReadingRequest { unit = normalise(unit); }
    }

    record PlanView(UUID id, UUID assetId, String title, ScheduleKind kind, Integer intervalDays, String usageUnit,
            BigDecimal usageInterval, LocalDate nextDueOn, BigDecimal nextDueUsage, BigDecimal latestUsage,
            boolean active, String due, String purpose) {}

    private final PlanRepository plans;
    private final RecordRepository records;
    private final ReadingRepository readings;
    private final MaintenanceRecords history;
    private final AssetAccess assets;
    private final AccessService access;
    private final Timeline timeline;

    MaintenanceController(PlanRepository plans, RecordRepository records, ReadingRepository readings,
            MaintenanceRecords history, AssetAccess assets, AccessService access, Timeline timeline) {
        this.plans = plans;
        this.records = records;
        this.readings = readings;
        this.history = history;
        this.assets = assets;
        this.access = access;
        this.timeline = timeline;
    }

    /** Overdue, due today and (within the window) upcoming work across the workspace. */
    @GetMapping("/maintenance")
    List<PlanView> due(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @RequestParam(defaultValue = "30") int days) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        if (days < 0 || days > 3650) throw Errors.badRequest("days must be 0 to 3650");
        var until = today().plusDays(days);
        return plans.findActive(workspaceId).stream()
                .map(p -> view(p, workspaceId))
                .filter(p -> !p.due().equals("NOT_DUE") || p.nextDueOn() != null && !p.nextDueOn().isAfter(until))
                .sorted(Comparator.comparing(PlanView::nextDueOn, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
    }

    @GetMapping("/assets/{assetId}/maintenance-plans")
    List<PlanView> plans(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return plans.findByAssetIdAndWorkspaceIdOrderByCreatedAt(assetId, workspaceId).stream()
                .map(p -> view(p, workspaceId))
                .toList();
    }

    @PostMapping("/assets/{assetId}/maintenance-plans") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public PlanView createPlan(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody PlanRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body);
        var plan = new MaintenancePlan(assetId, workspaceId);
        plan.apply(body);
        plans.saveAndFlush(plan);
        timeline.add(asset, user.id(), "maintenance.scheduled", "Maintenance scheduled: " + plan.getTitle(),
                plan.getId());
        return view(plan, workspaceId);
    }

    @PutMapping("/assets/{assetId}/maintenance-plans/{planId}") @Transactional
    public PlanView replacePlan(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID planId, @Valid @RequestBody PlanRequest body) {
        assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body);
        var plan = plan(planId, assetId, workspaceId);
        plan.apply(body);
        return view(plan, workspaceId);
    }

    @PostMapping("/assets/{assetId}/maintenance-plans/{planId}/complete")
    @ResponseStatus(HttpStatus.CREATED) @Transactional
    public MaintenanceRecords.RecordView complete(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId, @PathVariable UUID planId,
            @Valid @RequestBody Work body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var plan = activePlan(planId, assetId, workspaceId);
        check(body, workspaceId);
        var record = new MaintenanceRecord(assetId, workspaceId, planId);
        record.apply(plan.getTitle(), body, MaintenanceStatus.COMPLETED, plan.getNextDueOn());
        records.saveAndFlush(record);
        var usage = body.usageValue();
        if (plan.getKind() == ScheduleKind.USAGE_BASED) {
            if (usage != null) read(asset, plan.getUsageUnit(), usage, record.getCompletedAt());
            else usage = history.highest(assetId, workspaceId, plan.getUsageUnit());
        }
        plan.advance(LocalDate.ofInstant(record.getCompletedAt(), ZoneOffset.UTC), usage);
        timeline.add(asset, user.id(), "maintenance.completed", "Maintenance done: " + plan.getTitle(),
                record.getId());
        return MaintenanceRecords.view(record, workspaceId);
    }

    /** Records that an occurrence was missed and moves on to the next one. */
    @PostMapping("/assets/{assetId}/maintenance-plans/{planId}/miss")
    @ResponseStatus(HttpStatus.CREATED) @Transactional
    public MaintenanceRecords.RecordView miss(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId, @PathVariable UUID planId) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var plan = activePlan(planId, assetId, workspaceId);
        var record = new MaintenanceRecord(assetId, workspaceId, planId);
        record.apply(plan.getTitle(), new Work(null, null, null, null, null, null, null, null, null),
                MaintenanceStatus.MISSED, plan.getNextDueOn());
        records.saveAndFlush(record);
        plan.advance(today(), history.highest(assetId, workspaceId, plan.getUsageUnit()));
        timeline.add(asset, user.id(), "maintenance.missed", "Maintenance missed: " + plan.getTitle(),
                record.getId());
        return MaintenanceRecords.view(record, workspaceId);
    }

    @GetMapping("/assets/{assetId}/maintenance-records")
    List<MaintenanceRecords.RecordView> records(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return history.visible(assetId, workspaceId);
    }

    /** Work that did not come from a plan. */
    @PostMapping("/assets/{assetId}/maintenance-records") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public MaintenanceRecords.RecordView createRecord(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId, @Valid @RequestBody RecordRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body.work(), workspaceId);
        var record = new MaintenanceRecord(assetId, workspaceId, null);
        record.apply(body.title(), body.work(), body.status(), body.scheduledOn());
        records.saveAndFlush(record);
        // Work logged as finished is a completion, whether or not a schedule asked for it.
        var done = "COMPLETED".equals(String.valueOf(body.status()));
        timeline.add(asset, user.id(), done ? "maintenance.completed" : "maintenance.recorded",
                (done ? "Maintenance done: " : "Maintenance recorded: ") + body.title(), record.getId());
        return MaintenanceRecords.view(record, workspaceId);
    }

    @PutMapping("/assets/{assetId}/maintenance-records/{recordId}") @Transactional
    public MaintenanceRecords.RecordView replaceRecord(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId, @PathVariable UUID recordId,
            @Valid @RequestBody RecordRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body.work(), workspaceId);
        var record = records.findByIdAndAssetIdAndWorkspaceId(recordId, assetId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Record not found"));
        if (body.version() != null && !body.version().equals(record.getVersion())) {
            throw Errors.conflict("Someone else changed this record. Reload it.");
        }
        record.apply(body.title(), body.work(), body.status(), body.scheduledOn());
        records.saveAndFlush(record);
        timeline.add(asset, user.id(), "maintenance.updated",
                "Maintenance updated: " + body.title() + " (" + body.status() + ")", recordId);
        return MaintenanceRecords.view(record, workspaceId);
    }

    @GetMapping("/assets/{assetId}/maintenance-readings")
    List<MaintenanceRecords.ReadingView> readings(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return history.readings(assetId, workspaceId);
    }

    /** Returns the plans this reading has made due. */
    @PostMapping("/assets/{assetId}/maintenance-readings") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public List<PlanView> addReading(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody ReadingRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        read(asset, body.unit(), body.value(), body.readAt() == null ? Instant.now() : body.readAt());
        return plans.findByAssetIdAndWorkspaceIdOrderByCreatedAt(assetId, workspaceId).stream()
                .filter(p -> p.isActive() && body.unit().equals(p.getUsageUnit()))
                .map(p -> view(p, workspaceId))
                .filter(p -> p.due().equals("DUE"))
                .toList();
    }

    /** Meters only count up. ponytail: a replaced meter needs a new unit name. */
    private void read(Asset asset, String unit, BigDecimal value, Instant readAt) {
        var highest = history.highest(asset.getId(), asset.getWorkspaceId(), unit);
        if (highest != null && value.compareTo(highest) < 0) {
            throw Errors.badRequest("The reading is lower than one already recorded (" + highest + ")");
        }
        readings.save(new UsageReading(asset.getId(), asset.getWorkspaceId(), unit, value, readAt));
        readings.flush();
    }

    private PlanView view(MaintenancePlan p, UUID workspaceId) {
        var usage = p.getUsageUnit() == null ? null : history.highest(p.getAssetId(), workspaceId, p.getUsageUnit());
        var due = "NOT_DUE";
        if (!p.isActive()) {
            due = "NOT_DUE";
        } else if (p.getKind() == ScheduleKind.USAGE_BASED) {
            if (usage != null && usage.compareTo(p.getNextDueUsage()) >= 0) due = "DUE";
        } else if (p.getNextDueOn() != null && !p.getNextDueOn().isAfter(today())) {
            due = p.getNextDueOn().isBefore(today()) ? "OVERDUE" : "DUE";
        }
        return new PlanView(p.getId(), p.getAssetId(), p.getTitle(), p.getKind(), p.getIntervalDays(),
                p.getUsageUnit(), p.getUsageInterval(), p.getNextDueOn(), p.getNextDueUsage(), usage,
                p.isActive(), due, p.getPurpose());
    }

    private MaintenancePlan plan(UUID planId, UUID assetId, UUID workspaceId) {
        return plans.findByIdAndAssetIdAndWorkspaceId(planId, assetId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Plan not found"));
    }

    private MaintenancePlan activePlan(UUID planId, UUID assetId, UUID workspaceId) {
        var plan = plan(planId, assetId, workspaceId);
        if (!plan.isActive()) throw Errors.conflict("This plan is no longer active");
        return plan;
    }

    private static void check(PlanRequest p) {
        if (p.kind() == ScheduleKind.USAGE_BASED) {
            if (p.usageUnit() == null || p.usageInterval() == null || p.nextDueUsage() == null) {
                throw Errors.badRequest("Usage-based plans need usageUnit, usageInterval and nextDueUsage");
            }
        } else if (p.nextDueOn() == null) {
            throw Errors.badRequest("This plan needs nextDueOn");
        } else if (p.kind() == ScheduleKind.DATE_RECURRING && p.intervalDays() == null) {
            throw Errors.badRequest("Recurring plans need intervalDays");
        }
    }

    private void check(Work work, UUID workspaceId) {
        if (work.cost() != null && work.currency() == null) throw Errors.badRequest("A cost needs a currency");
        if (work.assigneeId() != null) {
            try {
                access.require(work.assigneeId(), workspaceId, Permission.READ_ASSETS);
            } catch (RuntimeException e) {
                throw Errors.badRequest("The assignee is not a member who can see assets");
            }
        }
    }

    private static String normalise(String raw) {
        var cleaned = Text.clean(raw);
        return cleaned == null ? null : cleaned.toLowerCase(java.util.Locale.ROOT);
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }
}
