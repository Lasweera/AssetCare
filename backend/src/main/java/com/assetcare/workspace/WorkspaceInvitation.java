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
public class WorkspaceInvitation {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID workspaceId;
    private String email;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM) private MemberRole role;
    private String tokenHash;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private InvitationStatus status = InvitationStatus.PENDING;
    private UUID invitedById;
    private Instant expiresAt;
    private Instant respondedAt;
    @CreationTimestamp private Instant createdAt;

    protected WorkspaceInvitation() {}

    WorkspaceInvitation(UUID workspaceId, String email, MemberRole role, String tokenHash, UUID invitedById,
            Instant expiresAt) {
        this.workspaceId = workspaceId;
        this.email = email;
        this.role = role;
        this.tokenHash = tokenHash;
        this.invitedById = invitedById;
        this.expiresAt = expiresAt;
    }

    UUID getId() { return id; }
    UUID getWorkspaceId() { return workspaceId; }
    String getEmail() { return email; }
    MemberRole getRole() { return role; }
    InvitationStatus getStatus() { return status; }
    Instant getExpiresAt() { return expiresAt; }
    Instant getRespondedAt() { return respondedAt; }
    Instant getCreatedAt() { return createdAt; }
}
