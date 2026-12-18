package com.assetcare.document;

import com.assetcare.asset.Asset;
import com.assetcare.asset.Timeline;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** Checks and stores uploads. Callers must already have decided the user may add to this asset. */
@Service
public class DocumentIntake {
    /** A checked upload that has not been stored yet. */
    private record Upload(byte[] content, FileType type, String name, String sha256) {}

    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final FileStorage storage;
    private final Timeline timeline;
    private final TransactionTemplate transaction;
    private final MalwareScanner scanner;

    DocumentIntake(DocumentRepository documents, DocumentVersionRepository versions, FileStorage storage,
            Timeline timeline, TransactionTemplate transaction, MalwareScanner scanner) {
        this.scanner = scanner;
        this.documents = documents;
        this.versions = versions;
        this.storage = storage;
        this.timeline = timeline;
        this.transaction = transaction;
    }

    /** recordId optionally files the document against a repair, maintenance record or inspection. */
    public DocumentView add(Asset asset, UUID userId, MultipartFile file, DocumentType type, String title,
            LocalDate expiresOn, UUID recordId) {
        var workspaceId = asset.getWorkspaceId();
        if (recordId != null && !documents.recordExists(recordId, asset.getId(), workspaceId)) {
            throw Errors.badRequest("Unknown record");
        }
        var upload = read(file);
        var name = Text.clean(title) == null ? upload.name() : title.strip();
        if (name.length() > 160) throw Errors.badRequest("Title is longer than 160 characters");
        return store(upload, key -> {
            var document = documents.saveAndFlush(
                    new Document(asset.getId(), workspaceId, type, name, expiresOn, userId, recordId));
            var version = version(document, 1, key, upload, userId);
            timeline.add(asset, userId, "document.uploaded", "Document added: " + document.getTitle(),
                    document.getId());
            return DocumentView.of(document, List.of(version), workspaceId);
        });
    }

    DocumentView.VersionView addVersion(Asset asset, UUID userId, Document document, MultipartFile file) {
        var upload = read(file);
        return store(upload, key -> {
            var next = versions.findFirstByDocumentIdOrderByVersionDesc(document.getId())
                    .map(v -> v.getVersion() + 1)
                    .orElse(1);
            var version = version(document, next, key, upload, userId);
            timeline.add(asset, userId, "document.version_added", "New version of " + document.getTitle(),
                    document.getId());
            return DocumentView.VersionView.of(version);
        });
    }

    private DocumentVersion version(Document document, int number, String key, Upload upload, UUID userId) {
        return versions.saveAndFlush(new DocumentVersion(document.getId(), number, key, upload.name(),
                upload.type().mimeType, upload.content().length, upload.sha256(), userId));
    }

    /** Writes the file, then the rows. A failed transaction leaves no orphaned file. */
    private <T> T store(Upload upload, Function<String, T> rows) {
        var key = UUID.randomUUID().toString();
        storage.save(key, upload.content());
        try {
            return transaction.execute(status -> rows.apply(key));
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
    }

    private Upload read(MultipartFile file) {
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var type = FileType.detect(content)
                .orElseThrow(() -> Errors.badRequest("Only PDF, PNG, JPEG and WebP files are accepted"));
        scanner.check(content);
        return new Upload(content, type, safeName(file.getOriginalFilename()), sha256(content));
    }

    /** For display and download only. The name is never used as a path. */
    private static String safeName(String original) {
        var name = original == null ? "" : original.substring(Math.max(original.lastIndexOf('/'),
                original.lastIndexOf('\\')) + 1);
        name = name.replaceAll("\\p{Cntrl}", "").strip();
        if (name.length() > 160) name = name.substring(name.length() - 160);
        return name.isEmpty() ? "document" : name;
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
