package com.assetcare.qr;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.AssetCatalog;
import com.assetcare.common.Errors;
import com.assetcare.security.AuthUser;
import com.assetcare.warranty.WarrantyRecords;
import com.assetcare.workspace.Permission;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ScanController {
    /** Only the fields the owner approved are filled in. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Passport(String publicCode, String name, String brand, String model, String category, String condition,
            String warranty) {}

    record ScanResult(UUID workspaceId, UUID assetId) {}

    private final QrCodeRepository codes;
    private final AssetCatalog catalog;
    private final AssetAccess assets;
    private final WarrantyRecords warranties;

    ScanController(QrCodeRepository codes, AssetCatalog catalog, AssetAccess assets, WarrantyRecords warranties) {
        this.codes = codes;
        this.catalog = catalog;
        this.assets = assets;
        this.warranties = warranties;
    }

    /** Signed-in scan: points a member at the asset. Everyone else gets 404. */
    @GetMapping("/api/v1/qr/{token}")
    ScanResult resolve(@AuthenticationPrincipal AuthUser user, @PathVariable String token) {
        var asset = assetFor(usable(token));
        assets.require(user.id(), asset.getWorkspaceId(), asset.getId(), Permission.READ_ASSETS);
        return new ScanResult(asset.getWorkspaceId(), asset.getId());
    }

    @GetMapping("/api/v1/public/passports/{token}")
    Passport passport(@PathVariable String token) {
        var code = usable(token);
        var asset = assetFor(code);
        if (!code.isPublicView() || asset.isArchived()) throw Errors.notFound("Passport not found");
        var shown = code.getPublicFields();
        return new Passport(
                asset.getPublicCode(),
                shown.contains("name") ? asset.getName() : null,
                shown.contains("brand") ? asset.getBrand() : null,
                shown.contains("model") ? asset.getModel() : null,
                shown.contains("category") ? catalog.categoryName(asset.getCategoryId()) : null,
                shown.contains("condition") && asset.getCondition() != null ? asset.getCondition().name() : null,
                shown.contains("warranty") ? warrantyState(asset) : null);
    }

    /** Only whether cover is recorded: no provider, terms or dates. */
    private String warrantyState(Asset asset) {
        var active = warranties.visible(asset.getId(), asset.getWorkspaceId()).stream()
                .anyMatch(w -> w.state().equals("ACTIVE"));
        return active ? "Active warranty recorded by the owner" : "No active warranty recorded";
    }

    private QrCode usable(String token) {
        return codes.findByToken(token)
                .filter(QrCode::isUsable)
                .orElseThrow(() -> Errors.notFound("Passport not found"));
    }

    private Asset assetFor(QrCode code) {
        return catalog.find(code.getAssetId()).orElseThrow(() -> Errors.notFound("Passport not found"));
    }
}
