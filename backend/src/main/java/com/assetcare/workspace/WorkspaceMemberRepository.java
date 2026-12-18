package com.assetcare.workspace;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMember, UUID> {
    record MemberView(UUID id, MemberRole role, Instant joinedAt, String displayName, String email) {}

    record Membership(Workspace workspace, MemberRole role) {}

    Optional<WorkspaceMember> findByWorkspaceIdAndUserId(UUID workspaceId, UUID userId);

    Optional<WorkspaceMember> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    @Query("""
            select new com.assetcare.workspace.WorkspaceMemberRepository$Membership(w, m.role)
            from WorkspaceMember m, Workspace w
            where w.id = m.workspaceId and m.userId = :userId and m.suspended = false order by m.createdAt""")
    List<Membership> findMemberships(UUID userId);

    @Query("""
            select new com.assetcare.workspace.WorkspaceMemberRepository$MemberView(
                m.id, m.role, m.createdAt, u.displayName, u.email)
            from WorkspaceMember m, User u
            where u.id = m.userId and m.workspaceId = :workspaceId order by m.createdAt""")
    List<MemberView> findViews(UUID workspaceId);

    @Query("""
            select count(m) > 0 from WorkspaceMember m, User u
            where u.id = m.userId and m.workspaceId = :workspaceId and u.email = :email""")
    boolean existsByEmail(UUID workspaceId, String email);

    @Query(value = "select count(*) from asset_assignment where member_id = :memberId and returned_at is null",
            nativeQuery = true)
    int countAssigned(UUID memberId);
}
