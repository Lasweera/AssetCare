package com.assetcare.asset;

import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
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

/** Main photo, saved filters, document search and suggested schedules. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class AssetExtrasController {
    /** documentId null removes the photo. */
    record PhotoRequest(UUID documentId) {}

    record FilterRequest(@NotBlank @Size(max = 80) String name, @NotBlank @Size(max = 1000) String query) {
        FilterRequest { name = Text.clean(name); }
    }

    record SavedFilter(UUID id, String name, String query) {}

    record Photo(UUID assetId, UUID documentId) {}

    record FoundDocument(UUID id, UUID assetId, String assetName, String type, String title, LocalDate expiresOn) {}

    record Suggestion(String title, int intervalDays, String source) {}

    private static final String GENERAL = "General suggestion, not the manufacturer's schedule";

    private final JdbcClient db;
    private final AccessService access;
    private final AssetAccess assets;
    private final AssetCatalog catalog;

    AssetExtrasController(JdbcClient db, AccessService access, AssetAccess assets, AssetCatalog catalog) {
        this.db = db;
        this.access = access;
        this.assets = assets;
        this.catalog = catalog;
    }

    /** Counted so the person's home screen can offer what they open most. Nobody else sees it. */
    @org.springframework.web.bind.annotation.PostMapping("/assets/{assetId}/opened")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void opened(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId, @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, com.assetcare.workspace.Permission.READ_ASSETS);
        db.sql("""
                insert into asset_view (user_id, asset_id) values (?, ?)
                on conflict (user_id, asset_id) do update
                set views = asset_view.views + 1, last_viewed_at = now()""")
                .params(user.id(), assetId).update();
    }

    record Product(String brand, String manufacturer, String model, UUID categoryId, String source) {}

    /** Suggestions from what this workspace has already registered. Nothing is looked up elsewhere. */
    @GetMapping("/product-suggestions")
    List<Product> products(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @RequestParam String q) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        var term = q.strip();
        if (term.length() < 3) return List.of();
        var like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return db.sql("""
                select brand, manufacturer, model, category_id, min(name) as source from asset
                where workspace_id = :w and (brand is not null or model is not null)
                    and (name ilike :like or model ilike :like or barcode = :term)
                group by brand, manufacturer, model, category_id order by source limit 5""")
                .param("w", workspaceId).param("like", like).param("term", term).query(Product.class).list();
    }

    @PutMapping("/assets/{assetId}/photo") @ResponseStatus(HttpStatus.NO_CONTENT)
    void setPhoto(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @RequestBody PhotoRequest body) {
        assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        if (body.documentId() != null && db.sql("""
                select count(*) from document where id = ? and asset_id = ? and workspace_id = ?
                    and type = 'PHOTO' and deleted_at is null""")
                .params(body.documentId(), assetId, workspaceId).query(Long.class).single() == 0) {
            throw Errors.badRequest("Upload the picture to this asset as a photo first");
        }
        db.sql("update asset set photo_document_id = ? where id = ?").params(body.documentId(), assetId).update();
    }

    @GetMapping("/saved-filters")
    List<SavedFilter> filters(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql("select id, name, query from saved_filter where user_id = ? and workspace_id = ? order by name")
                .params(user.id(), workspaceId).query(SavedFilter.class).list();
    }

    @PostMapping("/saved-filters") @ResponseStatus(HttpStatus.CREATED)
    SavedFilter saveFilter(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody FilterRequest body) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql("""
                insert into saved_filter (user_id, workspace_id, name, query) values (?, ?, ?, ?)
                on conflict (user_id, workspace_id, name) do update set query = excluded.query
                returning id, name, query""")
                .params(user.id(), workspaceId, body.name(), body.query()).query(SavedFilter.class).single();
    }

    @DeleteMapping("/saved-filters/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteFilter(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId, @PathVariable UUID id) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        if (db.sql("delete from saved_filter where id = ? and user_id = ? and workspace_id = ?")
                .params(id, user.id(), workspaceId).update() == 0) {
            throw Errors.notFound("Saved filter not found");
        }
    }

    /** Matches titles and asset names, within documents this workspace added. */
    @GetMapping("/documents")
    List<FoundDocument> documents(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @RequestParam(defaultValue = "") String q, @RequestParam(required = false) String type) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql("""
                select d.id, a.id as asset_id, a.name as asset_name, d.type::text as type, d.title, d.expires_on
                from document d join asset a on a.id = d.asset_id and a.workspace_id = d.workspace_id
                where d.workspace_id = :ws and d.deleted_at is null and a.archived_at is null
                    and (cast(:q as text) = '' or position(lower(:q) in lower(d.title)) > 0
                        or position(lower(:q) in lower(a.name)) > 0)
                    and (cast(:type as text) is null or d.type::text = :type)
                order by d.created_at desc limit 200""")
                .param("ws", workspaceId).param("q", q.strip()).param("type", type, java.sql.Types.VARCHAR)
                .query(FoundDocument.class).list();
    }

    @GetMapping("/assets/{assetId}/maintenance-suggestions")
    List<Suggestion> suggestions(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        var asset = assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        var category = catalog.categoryName(asset.getCategoryId());
        var name = category == null ? "" : category.toLowerCase(Locale.ROOT);
        if (name.contains("air conditioner")) {
            return List.of(new Suggestion("Clean filters", 30, GENERAL), new Suggestion("Full service", 180, GENERAL));
        }
        if (name.matches(".*\\b(cars|vans|motorcycles|vehicles)\\b.*")) {
            return List.of(new Suggestion("Service and oil change", 180, GENERAL),
                    new Suggestion("Check tyres", 30, GENERAL));
        }
        if (name.matches(".*(laptop|desktop|computer|printer|networking).*")) {
            return List.of(new Suggestion("Clean vents and update software", 180, GENERAL));
        }
        if (name.matches(".*(refrigerator|washing|microwave|water heater|appliance).*")) {
            return List.of(new Suggestion("Clean and inspect", 180, GENERAL));
        }
        return List.of(new Suggestion("Condition check", 365, GENERAL));
    }
}
