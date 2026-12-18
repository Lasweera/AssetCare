package com.assetcare.workspace;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.Tokens;
import com.assetcare.mail.MailService;
import com.assetcare.security.AuthUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class WorkspaceService {
    record WorkspaceView(UUID id, String name, WorkspaceType type, Instant createdAt, Instant updatedAt,
            MemberRole role) {
        static WorkspaceView of(Workspace w, MemberRole role) {
            return new WorkspaceView(w.getId(), w.getName(), w.getType(), w.getCreatedAt(), w.getUpdatedAt(), role);
        }
    }

    record InvitationView(UUID id, String email, MemberRole role, InvitationStatus status, Instant expiresAt,
            Instant respondedAt, Instant createdAt) {
        static InvitationView of(WorkspaceInvitation i) {
            return new InvitationView(i.getId(), i.getEmail(), i.getRole(), i.getStatus(), i.getExpiresAt(),
                    i.getRespondedAt(), i.getCreatedAt());
        }
    }

    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;
    private final WorkspaceInvitationRepository invitations;
    private final AccessService access;
    private final AuditLogRepository audit;
    private final MailService mail;
    private final TransactionTemplate transaction;

    WorkspaceService(WorkspaceRepository workspaces, WorkspaceMemberRepository members,
            WorkspaceInvitationRepository invitations, AccessService access, AuditLogRepository audit,
            MailService mail, TransactionTemplate transaction) {
        this.workspaces = workspaces;
        this.members = members;
        this.invitations = invitations;
        this.access = access;
        this.audit = audit;
        this.mail = mail;
        this.transaction = transaction;
    }

    List<WorkspaceView> list(UUID userId) {
        return members.findMemberships(userId).stream()
                .map(m -> WorkspaceView.of(m.workspace(), m.role()))
                .toList();
    }

    @Transactional
    public WorkspaceView create(UUID userId, String name, WorkspaceType type) {
        // PERSONAL is created once, at registration.
        if (type == WorkspaceType.PERSONAL) throw Errors.badRequest("A personal workspace already exists");
        var workspace = workspaces.saveAndFlush(new Workspace(name, type));
        members.save(new WorkspaceMember(workspace.getId(), userId, MemberRole.OWNER));
        audit.save(AuditLog.of("workspace.created", userId).workspace(workspace.getId()));
        return WorkspaceView.of(workspace, MemberRole.OWNER);
    }

    WorkspaceView get(UUID userId, UUID id) {
        var role = access.require(userId, id);
        return WorkspaceView.of(workspaces.findById(id).orElseThrow(), role);
    }

    WorkspaceView rename(UUID userId, UUID id, String name) {
        var role = access.require(userId, id, Permission.UPDATE_WORKSPACE);
        var workspace = workspaces.findById(id).orElseThrow();
        workspace.rename(name);
        return WorkspaceView.of(workspaces.saveAndFlush(workspace), role);
    }

    List<WorkspaceMemberRepository.MemberView> members(UUID userId, UUID id) {
        access.require(userId, id, Permission.READ_MEMBERS);
        return members.findViews(id);
    }

    @Transactional
    public void changeRole(UUID userId, UUID id, UUID memberId, MemberRole role) {
        var actor = access.require(userId, id, Permission.MANAGE_MEMBERS);
        var target = findMember(id, memberId);
        if (!actor.outranks(target.getRole()) || !actor.outranks(role)) {
            throw Errors.forbidden("You can only manage roles below your own");
        }
        audit.save(AuditLog.of("member.role_changed", userId).workspace(id).target(target.getUserId())
                .metadata(Map.of("from", target.getRole().name(), "to", role.name())));
        target.changeRole(role);
    }

    /** Removes someone else, or lets a non-owner leave. */
    @Transactional
    public void removeMember(UUID userId, UUID id, UUID memberId) {
        var actor = access.require(userId, id);
        var target = findMember(id, memberId);
        var leaving = target.getUserId().equals(userId);
        if (leaving && target.getRole() == MemberRole.OWNER) {
            throw Errors.badRequest("The owner cannot leave the workspace");
        }
        if (!leaving) {
            access.require(userId, id, Permission.MANAGE_MEMBERS);
            if (!actor.outranks(target.getRole())) {
                throw Errors.forbidden("You can only manage roles below your own");
            }
        }
        if (members.countAssigned(memberId) > 0) {
            throw Errors.conflict("Check in their assets first");
        }
        members.delete(target);
        audit.save(AuditLog.of(leaving ? "member.left" : "member.removed", userId)
                .workspace(id).target(target.getUserId()));
    }

    InvitationView invite(UUID userId, UUID id, String email, MemberRole role) {
        var actor = access.require(userId, id, Permission.MANAGE_MEMBERS);
        var workspace = workspaces.findById(id).orElseThrow();
        if (workspace.getType() == WorkspaceType.PERSONAL) {
            throw Errors.badRequest("Create a household or business workspace to invite people");
        }
        if (!actor.outranks(role)) throw Errors.forbidden("You can only invite roles below your own");
        if (members.existsByEmail(id, email)) throw Errors.badRequest("Already a member");

        var token = Tokens.random();
        var invitation = transaction.execute(status -> {
            invitations.cancelPending(id, email, InvitationStatus.PENDING, InvitationStatus.CANCELLED);
            var created = invitations.saveAndFlush(new WorkspaceInvitation(id, email, role, Tokens.hash(token),
                    userId, Instant.now().plus(Duration.ofDays(7))));
            audit.save(AuditLog.of("invitation.created", userId).workspace(id).target(created.getId()));
            return created;
        });
        // Sent after the commit, so a link never points at a rolled-back invitation.
        mail.send(email, "Invitation to " + workspace.getName() + " on AssetCare",
                "Sign in with this email address, then accept within 7 days:\n" + mail.link("invitations", token));
        return InvitationView.of(invitation);
    }

    List<InvitationView> invitations(UUID userId, UUID id) {
        access.require(userId, id, Permission.MANAGE_MEMBERS);
        return invitations.findTop100ByWorkspaceIdOrderByCreatedAtDesc(id).stream()
                .map(InvitationView::of)
                .toList();
    }

    @Transactional
    public void cancelInvitation(UUID userId, UUID id, UUID invitationId) {
        access.require(userId, id, Permission.MANAGE_MEMBERS);
        if (invitations.close(invitationId, id, InvitationStatus.CANCELLED, InvitationStatus.PENDING) == 0) {
            throw Errors.notFound("Invitation not found");
        }
        audit.save(AuditLog.of("invitation.cancelled", userId).workspace(id).target(invitationId));
    }

    /** The token alone is not enough: the signed-in email must be the invited one. */
    @Transactional
    public void respond(AuthUser user, String token, boolean accept) {
        var invitation = invitations.findOpen(Tokens.hash(token), user.email(), InvitationStatus.PENDING)
                .orElseThrow(() -> Errors.notFound("Invitation not found"));
        var status = accept ? InvitationStatus.ACCEPTED : InvitationStatus.REJECTED;
        if (invitations.close(invitation.getId(), invitation.getWorkspaceId(), status, InvitationStatus.PENDING) == 0) {
            throw Errors.notFound("Invitation not found");
        }
        if (accept) {
            members.save(new WorkspaceMember(invitation.getWorkspaceId(), user.id(), invitation.getRole()));
        }
        audit.save(AuditLog.of(accept ? "invitation.accepted" : "invitation.rejected", user.id())
                .workspace(invitation.getWorkspaceId()).target(invitation.getId()));
    }

    /** Scoped by workspace, so a member id from elsewhere is simply not found. */
    private WorkspaceMember findMember(UUID workspaceId, UUID memberId) {
        return members.findByIdAndWorkspaceId(memberId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Member not found"));
    }
}
