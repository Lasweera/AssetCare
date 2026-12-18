package com.assetcare.document;

import com.assetcare.common.Errors;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** File contents for other modules. Visibility rules are applied here. */
@Service
public class DocumentFiles {
    public record StoredFile(String fileName, String mimeType, String sha256, byte[] content) {}

    private final DocumentRecords records;
    private final DocumentVersionRepository versions;
    private final FileStorage storage;

    DocumentFiles(DocumentRecords records, DocumentVersionRepository versions, FileStorage storage) {
        this.records = records;
        this.versions = versions;
        this.storage = storage;
    }

    /** The newest version of a document this workspace may read. Check access to the asset first. */
    public StoredFile latest(UUID documentId, UUID assetId, UUID workspaceId) {
        records.readable(documentId, assetId, workspaceId);
        var version = versions.findFirstByDocumentIdOrderByVersionDesc(documentId)
                .orElseThrow(() -> Errors.notFound("Version not found"));
        try (var input = storage.load(version.getStorageKey()).getInputStream()) {
            return new StoredFile(version.getOriginalName(), version.getMimeType(), version.getSha256(),
                    input.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
