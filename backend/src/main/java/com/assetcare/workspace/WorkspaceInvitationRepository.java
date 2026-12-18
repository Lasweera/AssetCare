package com.assetcare.workspace;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface WorkspaceInvitationRepository extends JpaRepository<WorkspaceInvitation, UUID> {
    List<WorkspaceInvitation> findTop100ByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);

    @Query("""
            select i from WorkspaceInvitation i
            where i.tokenHash = :hash and i.email = :email
              and i.status = :pending and i.expiresAt > instant""")
    Optional<WorkspaceInvitation> findOpen(String hash, String email, InvitationStatus pending);

    @Modifying
    @Query("""
            update WorkspaceInvitation i set i.status = :cancelled, i.respondedAt = instant
            where i.workspaceId = :workspaceId and i.email = :email and i.status = :pending""")
    void cancelPending(UUID workspaceId, String email, InvitationStatus pending, InvitationStatus cancelled);

    /** Moves a pending invitation to its final state. Zero means someone else got there first. */
    @Modifying
    @Query("""
            update WorkspaceInvitation i set i.status = :status, i.respondedAt = instant
            where i.id = :id and i.workspaceId = :workspaceId and i.status = :pending""")
    int close(UUID id, UUID workspaceId, InvitationStatus status, InvitationStatus pending);
}
