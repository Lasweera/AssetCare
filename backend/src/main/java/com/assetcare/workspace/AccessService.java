package com.assetcare.workspace;

import com.assetcare.common.Errors;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The single tenant-isolation check. Every workspace-scoped action starts here. */
@Service
public class AccessService {
    private final WorkspaceMemberRepository members;

    AccessService(WorkspaceMemberRepository members) {
        this.members = members;
    }

    public MemberRole require(UUID userId, UUID workspaceId) {
        return member(userId, workspaceId).getRole();
    }

    private WorkspaceMember member(UUID userId, UUID workspaceId) {
        // 404 rather than 403, so outsiders cannot probe which workspaces exist.
        return members.findByWorkspaceIdAndUserId(workspaceId, userId)
                .filter(m -> !m.isSuspended())
                .orElseThrow(() -> Errors.notFound("Workspace not found"));
    }

    /** Whether the role covers the whole workspace for this; a limited manager's covers single assets only. */
    public boolean covers(UUID userId, UUID workspaceId, Permission permission) {
        var member = member(userId, workspaceId);
        return member.getRole().can(permission) && (!member.isLimited() || permission == Permission.READ_MEMBERS);
    }

    public MemberRole require(UUID userId, UUID workspaceId, Permission permission) {
        if (!covers(userId, workspaceId, permission)) throw Errors.forbidden("Your role does not allow this");
        return require(userId, workspaceId);
    }
}
