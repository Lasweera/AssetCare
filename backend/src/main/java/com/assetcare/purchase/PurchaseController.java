package com.assetcare.purchase;

import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.Timeline;
import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/assets/{assetId}/purchases")
class PurchaseController {
    record PurchaseRequest(
            @PastOrPresent LocalDate purchasedOn,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal price,
            @Pattern(regexp = "[A-Z]{3}") String currency,
            @Size(max = 160) String vendor,
            @Size(max = 160) String location,
            @Size(max = 80) String invoiceNumber,
            @Size(max = 80) String paymentRef,
            @Size(max = 2000) String notes) {
        PurchaseRequest {
            vendor = Text.clean(vendor);
            location = Text.clean(location);
            invoiceNumber = Text.clean(invoiceNumber);
            paymentRef = Text.clean(paymentRef);
            notes = Text.clean(notes);
        }
    }

    private final PurchaseRepository purchases;
    private final PurchaseRecords records;
    private final AssetAccess assets;
    private final Timeline timeline;
    private final AuditLogRepository audit;

    PurchaseController(PurchaseRepository purchases, PurchaseRecords records, AssetAccess assets, Timeline timeline,
            AuditLogRepository audit) {
        this.purchases = purchases;
        this.records = records;
        this.assets = assets;
        this.timeline = timeline;
        this.audit = audit;
    }

    @GetMapping
    List<PurchaseView> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return records.visible(assetId, workspaceId);
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
    public PurchaseView record(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody PurchaseRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body);
        var purchase = new Purchase(assetId, workspaceId, user.id());
        purchase.apply(body);
        purchases.saveAndFlush(purchase);
        // The summary leaves out the price: timelines get shared more widely than invoices.
        timeline.add(asset, user.id(), "purchase.recorded", "Purchase recorded", purchase.getId());
        return PurchaseView.of(purchase, workspaceId);
    }

    @PutMapping("/{purchaseId}") @Transactional
    public PurchaseView replace(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID purchaseId, @Valid @RequestBody PurchaseRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body);
        var purchase = purchases.findByIdAndAssetIdAndWorkspaceId(purchaseId, assetId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Purchase not found"));
        // Kept so that a correction never silently erases what was there.
        audit.save(AuditLog.of("purchase.updated", user.id()).workspace(workspaceId).target(purchaseId)
                .metadata(Map.of(
                        "previousPrice", String.valueOf(purchase.getPrice()),
                        "previousCurrency", String.valueOf(purchase.getCurrency()),
                        "previousDate", String.valueOf(purchase.getPurchasedOn()),
                        "previousVendor", String.valueOf(purchase.getVendor()),
                        "previousInvoice", String.valueOf(purchase.getInvoiceNumber()))));
        purchase.apply(body);
        purchases.saveAndFlush(purchase);
        timeline.add(asset, user.id(), "purchase.updated", "Purchase details corrected", purchaseId);
        return PurchaseView.of(purchase, workspaceId);
    }

    private static void check(PurchaseRequest body) {
        if (body.price() != null && body.currency() == null) throw Errors.badRequest("A price needs a currency");
    }
}
