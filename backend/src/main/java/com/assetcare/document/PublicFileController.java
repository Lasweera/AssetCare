package com.assetcare.document;

import com.assetcare.common.Errors;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Serves a file to whoever holds a link that has not expired. Access was checked when the link was made. */
@RestController
class PublicFileController {
    private final DownloadLinks links;
    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final FileStorage storage;

    PublicFileController(DownloadLinks links, DocumentRepository documents, DocumentVersionRepository versions,
            FileStorage storage) {
        this.links = links;
        this.documents = documents;
        this.versions = versions;
        this.storage = storage;
    }

    @GetMapping("/api/v1/public/files/{token}")
    ResponseEntity<Resource> download(@PathVariable String token) {
        var version = versions.findById(links.open(token))
                .filter(v -> documents.findById(v.getDocumentId()).filter(d -> !d.isDeleted()).isPresent())
                .orElseThrow(() -> Errors.notFound("This link has expired"));
        var disposition = ContentDisposition.attachment()
                .filename(version.getOriginalName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(version.getMimeType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(storage.load(version.getStorageKey()));
    }
}
