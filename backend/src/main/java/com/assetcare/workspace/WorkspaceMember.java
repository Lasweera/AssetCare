package com.assetcare.workspace;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class WorkspaceMember {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID workspaceId;
    private UUID userId;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private MemberRole role;
    @CreationTimestamp private Instant createdAt;
    private boolean suspended;
    /** A manager limited to one place or team; written with SQL. */
    @jakarta.persistence.Column(insertable = false, updatable = false) private UUID limitLocationId;
    @jakarta.persistence.Column(insertable = false, updatable = false) private UUID limitDepartmentId;

    protected WorkspaceMember() {}

    public WorkspaceMember(UUID workspaceId, UUID userId, MemberRole role) {
        this.workspaceId = workspaceId;
        this.userId = userId;
        this.role = role;
    }

    UUID getUserId() { return userId; }
    MemberRole getRole() { return role; }
    boolean isSuspended() { return suspended; }
    boolean isLimited() { return limitLocationId != null || limitDepartmentId != null; }
    void changeRole(MemberRole value) { role = value; }
}
