package com.assetcare.document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record DocumentView(UUID id, DocumentType type, String title, LocalDate expiresOn, Instant createdAt,
        List<VersionView> versions, UUID recordId, boolean fromPreviousOwner) {
    public record VersionView(int version, String fileName, String mimeType, int sizeBytes, String sha256,
            Instant uploadedAt) {
        static VersionView of(DocumentVersion v) {
            return new VersionView(v.getVersion(), v.getOriginalName(), v.getMimeType(), v.getSizeBytes(),
                    v.getSha256(), v.getCreatedAt());
        }
    }

    static DocumentView of(Document d, List<DocumentVersion> versions, UUID viewer) {
        return new DocumentView(d.getId(), d.getType(), d.getTitle(), d.getExpiresOn(), d.getCreatedAt(),
                versions.stream().map(VersionView::of).toList(), d.getRecordId(),
                !d.getWorkspaceId().equals(viewer));
    }
}
