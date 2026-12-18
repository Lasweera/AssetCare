package com.assetcare.past;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetCatalog;
import com.assetcare.asset.OwnershipHistory;
import com.assetcare.asset.OwnershipPeriod;
import com.assetcare.common.Errors;
import com.assetcare.component.ComponentRecords;
import com.assetcare.document.DocumentRecords;
import com.assetcare.inspection.InspectionRecords;
import com.assetcare.maintenance.MaintenanceRecords;
import com.assetcare.purchase.PurchaseRecords;
import com.assetcare.repair.RepairRecords;
import com.assetcare.security.AuthUser;
import com.assetcare.warranty.WarrantyRecords;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only: what a previous owner recorded stays readable to them after a transfer. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/past-assets")
class PastAssetController {
    record PastAsset(UUID assetId, String publicCode, String name, String brand, String model, Instant ownedFrom,
            Instant ownedUntil) {}

    private final AccessService access;
    private final OwnershipHistory ownership;
    private final AssetCatalog catalog;
    private final PurchaseRecords purchases;
    private final WarrantyRecords warranties;
    private final MaintenanceRecords maintenance;
    private final RepairRecords repairs;
    private final InspectionRecords inspections;
    private final ComponentRecords components;
    private final DocumentRecords documents;

    PastAssetController(AccessService access, OwnershipHistory ownership, AssetCatalog catalog,
            PurchaseRecords purchases, WarrantyRecords warranties, MaintenanceRecords maintenance,
            RepairRecords repairs, InspectionRecords inspections, ComponentRecords components,
            DocumentRecords documents) {
        this.access = access;
        this.ownership = ownership;
        this.catalog = catalog;
        this.purchases = purchases;
        this.warranties = warranties;
        this.maintenance = maintenance;
        this.repairs = repairs;
        this.inspections = inspections;
        this.components = components;
        this.documents = documents;
    }

    @GetMapping
    List<PastAsset> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return ownership.former(workspaceId).stream().map(this::view).toList();
    }

    @GetMapping("/{assetId}")
    Map<String, Object> records(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        var period = ownership.former(workspaceId).stream()
                .filter(p -> p.getAssetId().equals(assetId))
                .findFirst()
                .orElseThrow(() -> Errors.notFound("Asset not found"));
        var result = new LinkedHashMap<String, Object>();
        result.put("asset", view(period));
        result.put("purchases", purchases.visible(assetId, workspaceId));
        result.put("warranties", warranties.visible(assetId, workspaceId));
        result.put("maintenance", maintenance.visible(assetId, workspaceId));
        result.put("repairs", repairs.visible(assetId, workspaceId));
        result.put("inspections", inspections.visible(assetId, workspaceId));
        result.put("components", components.visible(assetId, workspaceId));
        result.put("documents", documents.visible(assetId, workspaceId));
        return result;
    }

    private PastAsset view(OwnershipPeriod period) {
        Asset asset = catalog.find(period.getAssetId()).orElseThrow();
        return new PastAsset(asset.getId(), asset.getPublicCode(), period.getAssetName(), asset.getBrand(),
                asset.getModel(), period.getStartedAt(), period.getEndedAt());
    }
}
