package com.assetcare.passport;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.AssetCatalog;
import com.assetcare.asset.OwnershipHistory;
import com.assetcare.asset.Timeline;
import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.component.ComponentRecords;
import com.assetcare.inspection.InspectionRecords;
import com.assetcare.maintenance.MaintenanceRecords;
import com.assetcare.repair.RepairRecords;
import com.assetcare.document.DocumentRecords;
import com.assetcare.purchase.PurchaseRecords;
import com.assetcare.security.AuthUser;
import com.assetcare.warranty.WarrantyRecords;
import com.assetcare.workspace.Permission;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/assets/{assetId}/passport")
class PassportController {
    private static final int TIMELINE_LIMIT = 1000;

    private final AssetAccess assets;
    private final AssetCatalog catalog;
    private final OwnershipHistory ownership;
    private final WarrantyRecords warranties;
    private final PurchaseRecords purchases;
    private final DocumentRecords documents;
    private final MaintenanceRecords maintenance;
    private final RepairRecords repairs;
    private final InspectionRecords inspections;
    private final ComponentRecords components;
    private final Timeline timeline;
    private final AuditLogRepository audit;

    private final com.assetcare.document.DocumentFiles files;

    PassportController(com.assetcare.document.DocumentFiles files, AssetAccess assets, AssetCatalog catalog, OwnershipHistory ownership,
            WarrantyRecords warranties, PurchaseRecords purchases, DocumentRecords documents, Timeline timeline,
            AuditLogRepository audit, MaintenanceRecords maintenance, RepairRecords repairs,
            InspectionRecords inspections, ComponentRecords components) {
        this.files = files;
        this.assets = assets;
        this.catalog = catalog;
        this.ownership = ownership;
        this.warranties = warranties;
        this.purchases = purchases;
        this.documents = documents;
        this.timeline = timeline;
        this.audit = audit;
        this.maintenance = maintenance;
        this.repairs = repairs;
        this.inspections = inspections;
        this.components = components;
    }

    @GetMapping
    Passport passport(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        return build(assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS));
    }

    /** Only photographs listed for this asset are put in, at most eight. */
    private java.util.List<byte[]> photographs(Passport passport, UUID assetId, UUID workspaceId,
            java.util.List<UUID> chosen) {
        if (chosen == null) return java.util.List.of();
        return passport.documents().stream()
                .filter(d -> "PHOTO".equals(String.valueOf(d.type())) && chosen.contains(d.id()))
                .limit(8)
                .map(d -> files.latest(d.id(), assetId, workspaceId).content())
                .toList();
    }

    /** Document files are not included: download them individually. */
    @GetMapping("/export")
    ResponseEntity<Object> export(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @RequestParam(defaultValue = "json") String format,
            @RequestParam(required = false) java.util.List<UUID> photo) {
        var asset = assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        var type = switch (format) {
            case "json" -> "application/json";
            case "csv" -> "text/csv;charset=UTF-8";
            case "pdf", "condition" -> "application/pdf";
            default -> throw Errors.badRequest("format must be json, csv, pdf or condition");
        };
        var passport = build(asset);
        Object body = switch (format) {
            case "csv" -> PassportExport.csv(passport);
            case "pdf" -> PassportExport.pdf(passport);
            case "condition" -> PassportExport.conditionReport(passport,
                    photographs(passport, asset.getId(), workspaceId, photo));
            default -> passport;
        };
        audit.save(AuditLog.of("passport.exported", user.id()).workspace(workspaceId).target(assetId));
        var disposition = ContentDisposition.attachment()
                .filename("passport-" + asset.getPublicCode() + "." + (format.equals("condition") ? "condition.pdf" : format))
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, type)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(body);
    }

    private Passport build(Asset a) {
        var workspace = a.getWorkspaceId();
        var identity = new Passport.Identity(a.getId(), a.getPublicCode(), a.getName(), a.getDescription(),
                catalog.categoryName(a.getCategoryId()), a.getBrand(), a.getManufacturer(), a.getModel(),
                a.getSerialNumber(), a.getSku(), a.getStatus().name(),
                a.getCondition() == null ? null : a.getCondition().name(), a.getCustomFields());
        var periods = ownership.of(a.getId()).stream()
                .map(p -> new Passport.Ownership(p.getStartedAt(), p.getEndedAt(),
                        p.getWorkspaceId().equals(workspace)))
                .toList();
        var events = timeline.visible(a, 0, TIMELINE_LIMIT).stream()
                .map(e -> new Passport.Event(e.getOccurredAt(), e.getType(), e.getSummary(),
                        e.getVerification().name(), e.getSource()))
                .toList();
        return new Passport("assetcare.passport", 2, Instant.now(), identity, periods,
                warranties.visible(a.getId(), workspace), purchases.visible(a.getId(), workspace),
                maintenance.visible(a.getId(), workspace), maintenance.readings(a.getId(), workspace),
                repairs.visible(a.getId(), workspace), inspections.visible(a.getId(), workspace),
                components.visible(a.getId(), workspace),
                documents.visible(a.getId(), workspace), events);
    }
}
