package com.assetcare.document;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.OwnershipHistory;
import com.assetcare.asset.Timeline;
import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class DocumentController {
    private final AccessService access;
    private final OwnershipHistory ownership;
    private final DownloadLinks links;
    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final DocumentRecords records;
    private final FileStorage storage;
    private final DocumentIntake intake;
    private final AssetAccess assets;
    private final Timeline timeline;
    private final AuditLogRepository audit;
    private final TransactionTemplate transaction;

    DocumentController(DocumentRepository documents, DocumentVersionRepository versions, DocumentRecords records, FileStorage storage, DocumentIntake intake,
            AssetAccess assets, Timeline timeline, AuditLogRepository audit, TransactionTemplate transaction,
            AccessService access, OwnershipHistory ownership, DownloadLinks links) {
        this.links = links;
        this.access = access;
        this.ownership = ownership;
        this.documents = documents;
        this.versions = versions;
        this.records = records;
        this.storage = storage;
        this.intake = intake;
        this.assets = assets;
        this.timeline = timeline;
        this.audit = audit;
        this.transaction = transaction;
    }

    @GetMapping("/assets/{assetId}/documents")
    List<DocumentView> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return records.visible(assetId, workspaceId);
    }

    @PostMapping(path = "/assets/{assetId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.CREATED)
    DocumentView upload(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @RequestPart("file") MultipartFile file,
            @RequestParam DocumentType type, @RequestParam(required = false) String title,
            @RequestParam(required = false) LocalDate expiresOn,
            @RequestParam(required = false) UUID recordId) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        return intake.add(asset, user.id(), file, type, title, expiresOn, recordId);
    }

    @PostMapping(path = "/assets/{assetId}/documents/{documentId}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    DocumentView.VersionView addVersion(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID documentId, @RequestPart("file") MultipartFile file) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var document = find(documentId, assetId, workspaceId);
        return intake.addVersion(asset, user.id(), document, file);
    }

    @GetMapping("/assets/{assetId}/documents/{documentId}/download")
    ResponseEntity<Resource> download(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID documentId,
            @RequestParam(required = false) Integer version) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return send(user, workspaceId, assetId, documentId, version);
    }

    /** A link that works for a minute without signing in, for handing to the browser or another app. */
    @GetMapping("/assets/{assetId}/documents/{documentId}/link")
    DownloadLinks.Link link(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID documentId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        records.readable(documentId, assetId, workspaceId);
        var found = versions.findFirstByDocumentIdOrderByVersionDesc(documentId)
                .orElseThrow(() -> Errors.notFound("Version not found"));
        audit.save(AuditLog.of("document.downloaded", user.id()).workspace(workspaceId).target(documentId));
        return links.to(found.getId());
    }

    /** For a previous owner: only documents they uploaded themselves. */
    @GetMapping("/past-assets/{assetId}/documents/{documentId}/download")
    ResponseEntity<Resource> downloadPast(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID documentId,
            @RequestParam(required = false) Integer version) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        if (ownership.former(workspaceId).stream().noneMatch(p -> p.getAssetId().equals(assetId))) {
            throw Errors.notFound("Asset not found");
        }
        return send(user, workspaceId, assetId, documentId, version);
    }

    private ResponseEntity<Resource> send(AuthUser user, UUID workspaceId, UUID assetId, UUID documentId,
            Integer version) {
        records.readable(documentId, assetId, workspaceId);
        var found = (version == null
                ? versions.findFirstByDocumentIdOrderByVersionDesc(documentId)
                : versions.findByDocumentIdAndVersion(documentId, version))
                .orElseThrow(() -> Errors.notFound("Version not found"));
        audit.save(AuditLog.of("document.downloaded", user.id()).workspace(workspaceId).target(documentId));
        // Always an attachment, so an uploaded file never renders in our origin.
        var disposition = ContentDisposition.attachment()
                .filename(found.getOriginalName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(found.getMimeType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(storage.load(found.getStorageKey()));
    }

    /** Hidden rather than destroyed: the record of what was attached stays. */
    @DeleteMapping("/assets/{assetId}/documents/{documentId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID documentId) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.MANAGE_ASSETS);
        transaction.executeWithoutResult(status -> {
            var document = find(documentId, assetId, workspaceId);
            document.delete();
            record(asset, user, "document.removed", "Document removed: " + document.getTitle(), document);
            audit.save(AuditLog.of("document.removed", user.id()).workspace(workspaceId).target(documentId));
        });
    }

    private Document find(UUID documentId, UUID assetId, UUID workspaceId) {
        return documents.findByIdAndAssetIdAndWorkspaceIdAndDeletedAtIsNull(documentId, assetId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Document not found"));
    }

    private void record(Asset asset, AuthUser user, String type, String summary, Document document) {
        timeline.add(asset, user.id(), type, summary, document.getId());
    }
}
