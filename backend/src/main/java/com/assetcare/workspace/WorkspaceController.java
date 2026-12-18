package com.assetcare.workspace;

import com.assetcare.common.Errors;
import com.assetcare.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class WorkspaceController {
    record CreateRequest(@NotBlank @Size(max = 80) String name, @NotNull WorkspaceType type) {
        CreateRequest { name = name == null ? null : name.strip(); }
    }

    record RenameRequest(@NotBlank @Size(max = 80) String name) {
        RenameRequest { name = name == null ? null : name.strip(); }
    }

    record RoleRequest(@NotNull MemberRole role) {}

    record InviteRequest(@NotBlank @Email @Size(max = 254) String email, @NotNull MemberRole role) {
        InviteRequest { email = email == null ? null : email.strip().toLowerCase(Locale.ROOT); }
    }

    record TokenRequest(@NotBlank @Size(max = 128) String token) {}

    private final WorkspaceService service;

    WorkspaceController(WorkspaceService service) {
        this.service = service;
    }

    @GetMapping("/workspaces")
    List<WorkspaceService.WorkspaceView> list(@AuthenticationPrincipal AuthUser user) {
        return service.list(user.id());
    }

    @PostMapping("/workspaces") @ResponseStatus(HttpStatus.CREATED)
    WorkspaceService.WorkspaceView create(@AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody CreateRequest body) {
        return service.create(user.id(), body.name(), body.type());
    }

    @GetMapping("/workspaces/{id}")
    WorkspaceService.WorkspaceView get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.get(user.id(), id);
    }

    @PatchMapping("/workspaces/{id}")
    WorkspaceService.WorkspaceView rename(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody RenameRequest body) {
        return service.rename(user.id(), id, body.name());
    }

    @GetMapping("/workspaces/{id}/members")
    List<WorkspaceMemberRepository.MemberView> members(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID id) {
        return service.members(user.id(), id);
    }

    @PatchMapping("/workspaces/{id}/members/{memberId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeRole(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @PathVariable UUID memberId,
            @Valid @RequestBody RoleRequest body) {
        service.changeRole(user.id(), id, memberId, assignable(body.role()));
    }

    @DeleteMapping("/workspaces/{id}/members/{memberId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMember(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @PathVariable UUID memberId) {
        service.removeMember(user.id(), id, memberId);
    }

    @GetMapping("/workspaces/{id}/invitations")
    List<WorkspaceService.InvitationView> invitations(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.invitations(user.id(), id);
    }

    @PostMapping("/workspaces/{id}/invitations") @ResponseStatus(HttpStatus.CREATED)
    WorkspaceService.InvitationView invite(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody InviteRequest body) {
        return service.invite(user.id(), id, body.email(), assignable(body.role()));
    }

    @DeleteMapping("/workspaces/{id}/invitations/{invitationId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @PathVariable UUID invitationId) {
        service.cancelInvitation(user.id(), id, invitationId);
    }

    @PostMapping("/invitations/accept") @ResponseStatus(HttpStatus.NO_CONTENT)
    void accept(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TokenRequest body) {
        service.respond(user, body.token(), true);
    }

    @PostMapping("/invitations/reject") @ResponseStatus(HttpStatus.NO_CONTENT)
    void reject(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TokenRequest body) {
        service.respond(user, body.token(), false);
    }

    private static MemberRole assignable(MemberRole role) {
        if (role == MemberRole.OWNER) throw Errors.badRequest("The owner role cannot be assigned");
        return role;
    }
}
