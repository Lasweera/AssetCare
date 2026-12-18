package com.assetcare.warranty;

import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.RecordCategory;
import com.assetcare.asset.Timeline;
import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.component.ComponentRecords;
import com.assetcare.document.DocumentRecords;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class WarrantyController {
    record WarrantyRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 160) String provider,
            @NotNull WarrantyType type,
            LocalDate startsOn,
            LocalDate endsOn,
            @Size(max = 4000) String coverage,
            @Size(max = 4000) String exclusions,
            @Size(max = 300) String claimContact,
            UUID documentId,
            UUID componentId) {
        WarrantyRequest {
            name = Text.clean(name);
            provider = Text.clean(provider);
            coverage = Text.clean(coverage);
            exclusions = Text.clean(exclusions);
            claimContact = Text.clean(claimContact);
        }
    }

    record ClaimRequest(
            @NotNull @PastOrPresent LocalDate submittedOn,
            @Size(max = 120) String reference,
            @NotBlank @Size(max = 2000) String reason,
            ClaimStatus status,
            @Size(max = 4000) String notes,
            @Size(max = 2000) String resolution) {
        ClaimRequest {
            reference = Text.clean(reference);
            reason = Text.clean(reason);
            notes = Text.clean(notes);
            resolution = Text.clean(resolution);
        }
    }

    record ClaimView(UUID id, LocalDate submittedOn, String reference, String reason, ClaimStatus status,
            String notes, String resolution) {
        static ClaimView of(WarrantyClaim c) {
            return new ClaimView(c.getId(), c.getSubmittedOn(), c.getReference(), c.getReason(), c.getStatus(),
                    c.getNotes(), c.getResolution());
        }
    }

    private final WarrantyRepository warranties;
    private final WarrantyClaimRepository claims;
    private final WarrantyRecords records;
    private final DocumentRecords documents;
    private final ComponentRecords components;
    private final AssetAccess assets;
    private final AccessService access;
    private final Timeline timeline;
    private final AuditLogRepository audit;

    WarrantyController(WarrantyRepository warranties, WarrantyClaimRepository claims, WarrantyRecords records,
            DocumentRecords documents, ComponentRecords components, AssetAccess assets, AccessService access, Timeline timeline,
            AuditLogRepository audit) {
        this.warranties = warranties;
        this.claims = claims;
        this.records = records;
        this.documents = documents;
        this.components = components;
        this.assets = assets;
        this.access = access;
        this.timeline = timeline;
        this.audit = audit;
    }

    @GetMapping("/warranties/expiring")
    List<WarrantyView> expiring(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @RequestParam(defaultValue = "30") int days) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        if (days < 0 || days > 3650) throw Errors.badRequest("days must be 0 to 3650");
        var today = LocalDate.now(ZoneOffset.UTC);
        return warranties.findExpiring(workspaceId, today, today.plusDays(days), RecordCategory.WARRANTY).stream()
                .map(w -> WarrantyView.of(w, workspaceId))
                .toList();
    }

    @GetMapping("/assets/{assetId}/warranties")
    List<WarrantyView> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return records.visible(assetId, workspaceId);
    }

    @PostMapping("/assets/{assetId}/warranties") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public WarrantyView create(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody WarrantyRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body, assetId, workspaceId);
        var warranty = new Warranty(assetId, workspaceId);
        warranty.apply(body);
        warranties.saveAndFlush(warranty);
        timeline.add(asset, user.id(), "warranty.added", "Warranty added: " + warranty.getName(), warranty.getId());
        return WarrantyView.of(warranty, workspaceId);
    }

    @PutMapping("/assets/{assetId}/warranties/{warrantyId}") @Transactional
    public WarrantyView replace(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID warrantyId, @Valid @RequestBody WarrantyRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body, assetId, workspaceId);
        var warranty = own(warrantyId, assetId, workspaceId);
        audit.save(AuditLog.of("warranty.updated", user.id()).workspace(workspaceId).target(warrantyId)
                .metadata(Map.of(
                        "previousName", warranty.getName(),
                        "previousStart", String.valueOf(warranty.getStartsOn()),
                        "previousEnd", String.valueOf(warranty.getEndsOn()))));
        warranty.apply(body);
        warranties.saveAndFlush(warranty);
        timeline.add(asset, user.id(), "warranty.updated", "Warranty corrected: " + warranty.getName(), warrantyId);
        return WarrantyView.of(warranty, workspaceId);
    }

    /** Claims stay with the workspace that made them; they are not shared on transfer. */
    @GetMapping("/assets/{assetId}/warranties/{warrantyId}/claims")
    List<ClaimView> claims(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID warrantyId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        own(warrantyId, assetId, workspaceId);
        return claims.findByWarrantyIdOrderBySubmittedOn(warrantyId).stream().map(ClaimView::of).toList();
    }

    @PostMapping("/assets/{assetId}/warranties/{warrantyId}/claims")
    @ResponseStatus(HttpStatus.CREATED) @Transactional
    public ClaimView claim(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID warrantyId, @Valid @RequestBody ClaimRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var warranty = own(warrantyId, assetId, workspaceId);
        var claim = new WarrantyClaim(warrantyId);
        claim.apply(body);
        claims.saveAndFlush(claim);
        timeline.add(asset, user.id(), "claim.submitted", "Warranty claim on " + warranty.getName(), claim.getId());
        return ClaimView.of(claim);
    }

    @PutMapping("/assets/{assetId}/warranties/{warrantyId}/claims/{claimId}") @Transactional
    public ClaimView updateClaim(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID warrantyId, @PathVariable UUID claimId,
            @Valid @RequestBody ClaimRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var warranty = own(warrantyId, assetId, workspaceId);
        var claim = claims.findByIdAndWarrantyId(claimId, warrantyId)
                .orElseThrow(() -> Errors.notFound("Claim not found"));
        var previous = claim.getStatus();
        claim.apply(body);
        if (previous != claim.getStatus()) {
            timeline.add(asset, user.id(), "claim.status_changed",
                    "Claim on " + warranty.getName() + " is now " + claim.getStatus(), claimId);
        }
        return ClaimView.of(claim);
    }

    private Warranty own(UUID warrantyId, UUID assetId, UUID workspaceId) {
        return warranties.findByIdAndAssetIdAndWorkspaceId(warrantyId, assetId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Warranty not found"));
    }

    private void check(WarrantyRequest body, UUID assetId, UUID workspaceId) {
        if (body.startsOn() != null && body.endsOn() != null && body.endsOn().isBefore(body.startsOn())) {
            throw Errors.badRequest("The warranty ends before it starts");
        }
        if (body.documentId() != null && !documents.belongs(body.documentId(), assetId, workspaceId)) {
            throw Errors.badRequest("Unknown document");
        }
        if (body.componentId() != null && !components.isVisible(body.componentId(), assetId, workspaceId)) {
            throw Errors.badRequest("Unknown component");
        }
    }
}
