package com.assetcare.document;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface DocumentVersionRepository extends JpaRepository<DocumentVersion, UUID> {
    List<DocumentVersion> findByDocumentIdInOrderByVersion(Collection<UUID> documentIds);

    Optional<DocumentVersion> findFirstByDocumentIdOrderByVersionDesc(UUID documentId);

    Optional<DocumentVersion> findByDocumentIdAndVersion(UUID documentId, int version);
}
