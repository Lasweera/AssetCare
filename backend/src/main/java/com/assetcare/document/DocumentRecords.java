package com.assetcare.document;

import com.assetcare.asset.RecordCategory;
import com.assetcare.asset.RecordVisibility;
import com.assetcare.common.Errors;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** A workspace reads its own documents, and earlier owners' photos when they were shared. */
@Service
public class DocumentRecords {
    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final RecordVisibility visibility;

    DocumentRecords(DocumentRepository documents, DocumentVersionRepository versions, RecordVisibility visibility) {
        this.documents = documents;
        this.versions = versions;
        this.visibility = visibility;
    }

    /** The caller must already have checked access to the asset. */
    public List<DocumentView> visible(UUID assetId, UUID workspaceId) {
        var found = new ArrayList<>(
                documents.findByAssetIdAndWorkspaceIdAndDeletedAtIsNullOrderByCreatedAt(assetId, workspaceId));
        for (var source : visibility.sources(assetId, workspaceId, RecordCategory.PHOTO)) {
            if (!source.equals(workspaceId)) {
                documents.findByAssetIdAndWorkspaceIdAndDeletedAtIsNullOrderByCreatedAt(assetId, source).stream()
                        .filter(d -> d.getType() == DocumentType.PHOTO)
                        .forEach(found::add);
            }
        }
        found.sort(Comparator.comparing(Document::getCreatedAt));
        var byDocument = versions.findByDocumentIdInOrderByVersion(found.stream().map(Document::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(DocumentVersion::getDocumentId));
        return found.stream()
                .map(d -> DocumentView.of(d, byDocument.getOrDefault(d.getId(), List.of()), workspaceId))
                .toList();
    }

    public boolean belongs(UUID documentId, UUID assetId, UUID workspaceId) {
        return documents.findByIdAndAssetIdAndWorkspaceIdAndDeletedAtIsNull(documentId, assetId, workspaceId)
                .isPresent();
    }

    Document readable(UUID documentId, UUID assetId, UUID workspaceId) {
        var photoSources = visibility.sources(assetId, workspaceId, RecordCategory.PHOTO);
        return documents.findById(documentId)
                .filter(d -> d.getAssetId().equals(assetId) && !d.isDeleted())
                .filter(d -> d.getWorkspaceId().equals(workspaceId)
                        || d.getType() == DocumentType.PHOTO && photoSources.contains(d.getWorkspaceId()))
                .orElseThrow(() -> Errors.notFound("Document not found"));
    }
}
