package com.assetcare.audit;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Append-only: a database trigger rejects updates and deletes. */
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {}
