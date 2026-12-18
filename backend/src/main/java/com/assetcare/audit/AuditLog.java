package com.assetcare.audit;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class AuditLog {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private String action;
    private UUID actorId;
    private UUID workspaceId;
    private String targetId;
    private String ipAddress;
    @JdbcTypeCode(SqlTypes.JSON) private Map<String, String> metadata;
    @CreationTimestamp private Instant createdAt;

    protected AuditLog() {}

    private AuditLog(String action, UUID actorId) {
        this.action = action;
        this.actorId = actorId;
    }

    public static AuditLog of(String action, UUID actorId) {
        return new AuditLog(action, actorId);
    }

    public AuditLog workspace(UUID id) { workspaceId = id; return this; }
    public AuditLog target(UUID id) { targetId = id.toString(); return this; }
    public AuditLog ip(String address) { ipAddress = address; return this; }
    public AuditLog metadata(Map<String, String> values) { metadata = values; return this; }
}
