package com.assetcare.insight;

import com.assetcare.asset.AssetAccess;
import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Csv;
import com.assetcare.common.Errors;
import com.assetcare.common.Pdf;
import com.assetcare.common.RateLimited;
import com.assetcare.document.DocumentFiles;
import com.assetcare.document.DocumentRecords;
import com.assetcare.document.DocumentType;
import com.assetcare.security.AuthUser;
import com.assetcare.warranty.WarrantyRecords;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A download to keep offline for after a theft, fire or flood. It is never available by public link. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/recovery-pack")
class RecoveryPackController {
    private static final long MAX_BYTES = 100L * 1024 * 1024;
    private static final Set<DocumentType> EVIDENCE = Set.of(DocumentType.PHOTO, DocumentType.RECEIPT,
            DocumentType.INVOICE, DocumentType.WARRANTY, DocumentType.INSURANCE);
    private static final List<String> COLUMNS = List.of("ID", "Name", "Brand", "Model", "Serial number",
            "Replacement value", "Currency", "Insurer", "Policy number", "Insured until", "Warranties", "Files");

    record PackRequest(@NotEmpty @Size(max = 50) List<@NotNull UUID> assetIds) {}

    private record Cover(String replacementValue, String currency, String insurer, String policyNumber,
            String insuredUntil) {}

    private final AssetAccess assets;
    private final AccessService access;
    private final DocumentRecords documents;
    private final DocumentFiles files;
    private final WarrantyRecords warranties;
    private final JdbcClient db;
    private final AuditLogRepository audit;

    RecoveryPackController(AssetAccess assets, AccessService access, DocumentRecords documents, DocumentFiles files,
            WarrantyRecords warranties, JdbcClient db, AuditLogRepository audit) {
        this.assets = assets;
        this.access = access;
        this.documents = documents;
        this.files = files;
        this.warranties = warranties;
        this.db = db;
        this.audit = audit;
    }

    @RateLimited
    @PostMapping
    ResponseEntity<byte[]> create(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody PackRequest body) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        var rows = new ArrayList<List<String>>();
        var out = new ByteArrayOutputStream();
        var total = 0L;
        try (var zip = new ZipOutputStream(out)) {
            for (var assetId : body.assetIds().stream().distinct().toList()) {
                var asset = assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
                var included = 0;
                for (var document : documents.visible(assetId, workspaceId)) {
                    if (!EVIDENCE.contains(document.type())) continue;
                    var file = files.latest(document.id(), assetId, workspaceId);
                    total += file.content().length;
                    if (total > MAX_BYTES) throw Errors.badRequest("Over 100 MB of files. Choose fewer assets.");
                    var name = file.fileName().replaceAll("[\\\\/:*?\"<>|]", "_");
                    add(zip, "files/" + asset.getPublicCode() + "/" + ++included + "-" + name, file.content());
                }
                var cover = db.sql("""
                        select replacement_value::text as replacement_value, currency, insurer, policy_number,
                            insured_until::text as insured_until
                        from asset_insurance where asset_id = ? and workspace_id = ?""")
                        .params(assetId, workspaceId).query(Cover.class).optional()
                        .orElse(new Cover(null, null, null, null, null));
                var covered = String.join("; ", warranties.visible(assetId, workspaceId).stream()
                        .map(w -> w.name() + (w.endsOn() == null ? "" : " to " + w.endsOn())).toList());
                rows.add(java.util.stream.Stream.of(asset.getPublicCode(), asset.getName(), asset.getBrand(),
                                asset.getModel(), asset.getSerialNumber(), cover.replacementValue(), cover.currency(),
                                cover.insurer(), cover.policyNumber(), cover.insuredUntil(), covered,
                                String.valueOf(included))
                        .map(v -> v == null ? "" : v)
                        .toList());
            }
            add(zip, "inventory.csv", Csv.table(COLUMNS, rows));
            add(zip, "inventory.pdf", Pdf.render(lines(rows)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        audit.save(AuditLog.of("recovery_pack.created", user.id()).workspace(workspaceId)
                .metadata(Map.of("assets", String.valueOf(rows.size()))));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "application/zip")
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("recovery-pack.zip").build().toString())
                .body(out.toByteArray());
    }

    private static void add(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }

    private static List<Pdf.Line> lines(List<List<String>> rows) {
        var lines = new ArrayList<Pdf.Line>();
        lines.add(new Pdf.Line("Emergency inventory", true, 16));
        lines.add(new Pdf.Line("Prepared " + LocalDate.now(ZoneOffset.UTC)
                + ". Values are the owner's estimates. Keep this file somewhere safe.", false, 10));
        for (var row : rows) {
            lines.add(new Pdf.Line("", false, 8));
            lines.add(new Pdf.Line(row.get(1) + " (" + row.get(0) + ")", true, 12));
            for (var i = 2; i < row.size(); i++) {
                if (!row.get(i).isEmpty()) lines.add(new Pdf.Line(COLUMNS.get(i) + ": " + row.get(i), false, 10));
            }
        }
        return lines;
    }
}
