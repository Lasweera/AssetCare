package com.assetcare.asset;

import com.assetcare.common.PageView;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.http.HttpStatus;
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

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/assets")
class AssetController {
    record AssetView(UUID id, String publicCode, String name, String description, UUID categoryId, String brand,
            String manufacturer, String model, String serialNumber, String sku, AssetStatus status,
            AssetCondition condition, List<String> tags, Map<String, String> customFields, Integer version,
            Instant archivedAt, Instant createdAt, Instant updatedAt, UUID locationId, String barcode,
            String externalProductId, String conditionLabel, UUID photoDocumentId, String assetType,
            String acquisitionMethod, String ownershipStatus, String statusLabel) {
        static AssetView of(Asset a) {
            return new AssetView(a.getId(), a.getPublicCode(), a.getName(), a.getDescription(), a.getCategoryId(),
                    a.getBrand(), a.getManufacturer(), a.getModel(), a.getSerialNumber(), a.getSku(), a.getStatus(),
                    a.getCondition(), a.getTags(), a.getCustomFields(), a.getVersion(), a.getArchivedAt(),
                    a.getCreatedAt(), a.getUpdatedAt(), a.getLocationId(), a.getBarcode(), a.getExternalProductId(),
                    a.getConditionLabel(), a.getPhotoDocumentId(), a.getAssetType(), a.getAcquisitionMethod(),
                    a.getOwnershipStatus(), a.getStatusLabel());
        }
    }

    record Registered(AssetView asset, boolean duplicateSerialNumber) {}

    record EventView(UUID id, String type, Instant occurredAt, String summary, UUID actorId, String source,
            VerificationStatus verification, UUID recordId, String actorName) {
        static EventView of(AssetEvent e, Map<UUID, String> names) {
            return new EventView(e.getId(), e.getType(), e.getOccurredAt(), e.getSummary(), e.getActorId(),
                    e.getSource(), e.getVerification(), e.getRecordId(),
                    e.getActorId() == null ? null : names.get(e.getActorId()));
        }
    }

    private final AssetService service;
    private final AssetAccess assets;
    private final Timeline timeline;
    private final JdbcClient db;

    AssetController(AssetService service, AssetAccess assets, Timeline timeline, JdbcClient db) {
        this.db = db;
        this.service = service;
        this.assets = assets;
        this.timeline = timeline;
    }

    /** Only people of this workspace are named: who a previous owner was stays private. */
    private Map<UUID, String> memberNames(UUID workspaceId) {
        record Name(UUID id, String name) {}
        return db.sql("""
                select u.id, u.display_name as name from workspace_member m join users u on u.id = m.user_id
                where m.workspace_id = ?""")
                .param(workspaceId).query(Name.class).list().stream()
                .collect(java.util.stream.Collectors.toMap(Name::id, Name::name));
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    Registered register(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody AssetDetails body) {
        var result = service.register(user.id(), workspaceId, body);
        return new Registered(AssetView.of(result.asset()), result.duplicateSerialNumber());
    }

    @GetMapping
    PageView<AssetView> search(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) AssetStatus status,
            @RequestParam(required = false) AssetCondition condition,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "false") boolean archived,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "created") String sort,
            @RequestParam(required = false) UUID locationId,
            @RequestParam(required = false) UUID memberId,
            @RequestParam(required = false) String warranty,
            @RequestParam(required = false) String maintenance,
            @RequestParam(required = false) java.time.LocalDate purchasedFrom,
            @RequestParam(required = false) java.time.LocalDate purchasedTo,
            @RequestParam(required = false) java.math.BigDecimal priceMin,
            @RequestParam(required = false) java.math.BigDecimal priceMax) {
        var related = new AssetSearch.Related(locationId, memberId, warranty, maintenance, purchasedFrom,
                purchasedTo, priceMin, priceMax);
        var filter = new AssetService.Filter(q, status, condition, categoryId, archived, related);
        return PageView.of(service.search(user.id(), workspaceId, filter, page, size, sort), AssetView::of);
    }

    @GetMapping("/{assetId}")
    AssetView get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        return AssetView.of(assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS));
    }

    @PutMapping("/{assetId}")
    AssetView replace(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody AssetDetails body) {
        return AssetView.of(service.replace(user.id(), workspaceId, assetId, body));
    }

    @DeleteMapping("/{assetId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        service.setArchived(user.id(), workspaceId, assetId, true);
    }

    @PostMapping("/{assetId}/restore") @ResponseStatus(HttpStatus.NO_CONTENT)
    void restore(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        service.setArchived(user.id(), workspaceId, assetId, false);
    }

    @GetMapping("/{assetId}/timeline")
    PageView<EventView> timeline(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") @jakarta.validation.constraints.Pattern(regexp = "[a-z]{0,20}") String kind) {
        var asset = assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        var events = timeline.visible(asset, kind.isEmpty() ? "" : kind + ".", Math.max(page, 0), 50);
        var names = memberNames(workspaceId);
        return PageView.of(events, e -> EventView.of(e, names));
    }
}
