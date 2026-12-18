package com.assetcare.insight;

import com.assetcare.common.Errors;
import com.assetcare.asset.AssetAccess;
import com.assetcare.common.RateLimited;
import com.assetcare.document.DocumentFiles;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.Permission;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Reads a document on this server. Nothing is sent elsewhere and nothing is saved. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/assets/{assetId}/documents/{documentId}/suggestions")
class SuggestionController {
    private static final int PAGES = 5;

    record Duplicate(UUID documentId, UUID assetId, String title) {}

    record Result(boolean readable, String suggestedType, List<DocumentReader.Suggestion> suggestions,
            List<Duplicate> sameFileElsewhere, String note) {}

    private final AssetAccess assets;
    private final DocumentFiles files;
    private final JdbcClient db;
    private final TextRecognition recognition;

    SuggestionController(AssetAccess assets, DocumentFiles files, JdbcClient db, TextRecognition recognition) {
        this.recognition = recognition;
        this.assets = assets;
        this.files = files;
        this.db = db;
    }

    @RateLimited
    @GetMapping
    Result suggest(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID documentId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        var off = db.sql("""
                select granted from user_consent where user_id = ? and purpose = 'AUTOMATIC_READING'
                order by id desc limit 1""")
                .param(user.id()).query(Boolean.class).optional().filter(granted -> !granted).isPresent();
        if (off) throw Errors.conflict("Automatic reading is turned off in your settings");
        var file = files.latest(documentId, assetId, workspaceId);
        var duplicates = db.sql("""
                select distinct d.id as document_id, d.asset_id, d.title
                from document d join document_version v on v.document_id = d.id
                where d.workspace_id = ? and d.id <> ? and d.deleted_at is null and v.sha256 = ?""")
                .params(workspaceId, documentId, file.sha256()).query(Duplicate.class).list();
        var pdf = file.mimeType().equals("application/pdf");
        var text = pdf ? text(file.content()) : "";
        var recognised = false;
        if (text.isBlank()) {
            text = pdf ? recognition.scannedPdf(file.content()) : recognition.image(file.content());
            recognised = true;
        }
        if (text.isBlank()) {
            return new Result(false, null, List.of(), duplicates, recognition.available()
                    ? "No text could be read from this file."
                    : "No text could be read. Reading photos and scanned pages is not turned on.");
        }
        return new Result(true, DocumentReader.type(text), DocumentReader.read(text), duplicates, recognised
                ? "Read from a picture, so mistakes are likely. Check every suggestion against the document."
                : "Check every suggestion against the document before using it.");
    }

    private static String text(byte[] pdf) {
        try (var document = Loader.loadPDF(pdf)) {
            var stripper = new PDFTextStripper();
            stripper.setEndPage(PAGES);
            var text = stripper.getText(document);
            return text.length() > 100_000 ? text.substring(0, 100_000) : text;
        } catch (IOException | RuntimeException e) {
            // Damaged or password protected.
            return "";
        }
    }
}
