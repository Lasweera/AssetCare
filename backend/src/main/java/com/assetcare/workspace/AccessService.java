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
        // 404 rather than 403, so outsiders cannot probe which workspaces exist.
        return members.findByWorkspaceIdAndUserId(workspaceId, userId)
                .filter(m -> !m.isSuspended())
                .orElseThrow(() -> Errors.notFound("Workspace not found"))
                .getRole();
    }

    public MemberRole require(UUID userId, UUID workspaceId, Permission permission) {
        var role = require(userId, workspaceId);
        if (!role.can(permission)) throw Errors.forbidden("Your role does not allow this");
        return role;
    }
}
