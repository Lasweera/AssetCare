package com.assetcare.asset;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.persistence.criteria.Predicate;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AssetService {
    record Filter(String q, AssetStatus status, AssetCondition condition, UUID categoryId, boolean archived,
            AssetSearch.Related related) {}

    record Registration(Asset asset, boolean duplicateSerialNumber) {}

    /** Crockford base32: no I, L, O or U, so codes can be read aloud and typed. */
    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AssetRepository assets;
    private final AssetCategoryRepository categories;
    private final AssetAccess assetAccess;
    private final AccessService access;
    private final Timeline timeline;
    private final AuditLogRepository audit;
    private final OwnershipHistory ownership;
    private final AssetSearch related;

    private final org.springframework.jdbc.core.simple.JdbcClient db;

    AssetService(org.springframework.jdbc.core.simple.JdbcClient db, AssetRepository assets, AssetCategoryRepository categories, AssetAccess assetAccess,
            AccessService access, Timeline timeline, AuditLogRepository audit, OwnershipHistory ownership,
            AssetSearch related) {
        this.db = db;
        this.assets = assets;
        this.categories = categories;
        this.assetAccess = assetAccess;
        this.access = access;
        this.timeline = timeline;
        this.audit = audit;
        this.ownership = ownership;
        this.related = related;
    }

    @Transactional
    public Registration register(UUID userId, UUID workspaceId, AssetDetails details) {
        access.require(userId, workspaceId, Permission.WRITE_ASSETS);
        check(workspaceId, details);
        details = withOwnStatus(workspaceId, details);
        // A warning, not a rule: two items can share a serial number. Checked before saving.
        var duplicate = details.serialNumber() != null && assets
                .existsByWorkspaceIdAndSerialNumberIgnoreCaseAndArchivedAtIsNull(workspaceId, details.serialNumber());
        var asset = new Asset(workspaceId, newPublicCode(), userId);
        asset.apply(details);
        assets.saveAndFlush(asset);
        ownership.start(asset.getId(), workspaceId, null, null);
        timeline.add(asset, userId, "asset.registered", "Asset registered", null);
        return new Registration(asset, duplicate);
    }

    @Transactional
    public Asset replace(UUID userId, UUID workspaceId, UUID assetId, AssetDetails details) {
        var asset = assetAccess.requireActive(userId, workspaceId, assetId, Permission.WRITE_ASSETS);
        if (details.version() == null) throw Errors.badRequest("version is required");
        if (!details.version().equals(asset.getVersion())) {
            throw Errors.conflict("Someone else changed this asset. Reload it.");
        }
        check(workspaceId, details);
        // Changing the built-in status while leaving the old name in place drops the name.
        if (details.statusLabel() != null && details.statusLabel().equals(asset.getStatusLabel())
                && details.status() != null && details.status() != asset.getStatus()) {
            details = details.withoutStatusLabel();
        }
        details = withOwnStatus(workspaceId, details);
        var oldStatus = asset.getStatus();
        var oldCondition = asset.getCondition();
        asset.apply(details);
        assets.saveAndFlush(asset);
        if (oldStatus != asset.getStatus()) {
            timeline.add(asset, userId, "asset.status_changed",
                    "Status changed from " + label(oldStatus) + " to " + label(asset.getStatus()), null);
        }
        if (!Objects.equals(oldCondition, asset.getCondition())) {
            timeline.add(asset, userId, "asset.condition_changed",
                    "Condition changed from " + label(oldCondition) + " to " + label(asset.getCondition()), null);
        }
        timeline.add(asset, userId, "asset.updated", "Asset details updated", null);
        return asset;
    }

    /** Assets are never hard-deleted, so their history stays intact. */
    @Transactional
    public void setArchived(UUID userId, UUID workspaceId, UUID assetId, boolean archived) {
        var asset = assetAccess.require(userId, workspaceId, assetId, Permission.MANAGE_ASSETS);
        if (asset.isArchived() == archived) return;
        if (archived) asset.archive();
        else asset.restore();
        var type = archived ? "asset.archived" : "asset.restored";
        timeline.add(asset, userId, type, archived ? "Asset archived" : "Asset restored", null);
        audit.save(AuditLog.of(type, userId).workspace(workspaceId).target(assetId));
    }

    Page<Asset> search(UUID userId, UUID workspaceId, Filter filter, int page, int size, String sort) {
        access.require(userId, workspaceId, Permission.READ_ASSETS);
        var order = switch (sort) {
            case "name" -> Sort.by("name");
            case "created" -> Sort.by(Sort.Direction.DESC, "createdAt");
            case "updated" -> Sort.by(Sort.Direction.DESC, "updatedAt");
            default -> throw Errors.badRequest("sort must be name, created or updated");
        };
        if (page < 0 || size < 1 || size > 100) throw Errors.badRequest("page must be 0 or more, size 1 to 100");
        List<UUID> categoryIds = new ArrayList<>();
        if (filter.categoryId() != null) {
            categoryIds.add(filter.categoryId());
            categoryIds.addAll(categories.findChildIds(filter.categoryId(), workspaceId));
        }
        var matching = related.matching(workspaceId, filter.related());
        Specification<Asset> spec = (root, query, cb) -> {
            var where = new ArrayList<Predicate>();
            where.add(cb.equal(root.get("workspaceId"), workspaceId));
            if (matching != null) where.add(matching.isEmpty() ? cb.disjunction() : root.get("id").in(matching));
            if (!filter.archived()) where.add(cb.isNull(root.get("archivedAt")));
            if (filter.status() != null) where.add(cb.equal(root.get("status"), filter.status()));
            if (filter.condition() != null) where.add(cb.equal(root.get("condition"), filter.condition()));
            if (!categoryIds.isEmpty()) where.add(root.get("categoryId").in(categoryIds));
            if (filter.q() != null && !filter.q().isBlank()) {
                var term = filter.q().strip().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                var pattern = "%" + term + "%";
                where.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, '\\'),
                        cb.like(cb.lower(root.get("brand")), pattern, '\\'),
                        cb.like(cb.lower(root.get("model")), pattern, '\\'),
                        cb.like(cb.lower(root.get("serialNumber")), pattern, '\\'),
                        cb.like(cb.lower(root.get("barcode")), pattern, '\\'),
                        cb.like(cb.lower(root.get("publicCode")), pattern, '\\')));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
        return assets.findAll(spec, PageRequest.of(page, size, order.and(Sort.by("id"))));
    }

    /** A status the workspace has named also decides which built-in status the asset is in. */
    private AssetDetails withOwnStatus(UUID workspaceId, AssetDetails details) {
        if (details.statusLabel() == null) return details;
        var base = db.sql("select base::text from workspace_status where workspace_id = ? and name = ?")
                .params(workspaceId, details.statusLabel()).query(String.class).optional()
                .orElseThrow(() -> Errors.badRequest("Unknown status"));
        return details.withStatus(AssetStatus.valueOf(base));
    }

    private void check(UUID workspaceId, AssetDetails details) {
        if (details.status() == AssetStatus.TRANSFERRED) {
            throw Errors.badRequest("Only an ownership transfer can mark an asset transferred");
        }
        if (details.categoryId() != null
                && categories.findVisibleById(details.categoryId(), workspaceId).isEmpty()) {
            throw Errors.badRequest("Unknown category");
        }
    }

    private static String label(Enum<?> value) {
        return value == null ? "not set" : value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static String newPublicCode() {
        var code = new StringBuilder("AC");
        for (var i = 0; i < 12; i++) {
            if (i % 4 == 0) code.append('-');
            code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
