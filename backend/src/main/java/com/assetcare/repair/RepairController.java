package com.assetcare.repair;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.VerificationStatus;
import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.RateLimited;
import com.assetcare.common.Text;
import com.assetcare.mail.MailService;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.InvitationStatus;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The owner's side. The provider's side is ServiceJobController. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}")
class RepairController {
    static final Set<String> SHAREABLE =
            Set.of("brand", "manufacturer", "model", "serialNumber", "repairHistory", "components");

    record RepairRequest(
            @NotBlank @Size(max = 200) String issue,
            @Size(max = 4000) String description,
            @Size(max = 4000) String diagnosis,
            @Size(max = 4000) String actions,
            @Size(max = 160) String providerName,
            @Size(max = 160) String technician,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal labourCost,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal partsCost,
            @Pattern(regexp = "[A-Z]{3}") String currency,
            /** The version last read. If given and out of date, the edit is refused. */
            Integer version) {
        RepairRequest {
            issue = Text.clean(issue);
            description = Text.clean(description);
            diagnosis = Text.clean(diagnosis);
            actions = Text.clean(actions);
            providerName = Text.clean(providerName);
            technician = Text.clean(technician);
        }
    }

    record StatusRequest(@NotNull RepairStatus status) {}

    record Decision(@NotNull Boolean approved) {}

    record InviteRequest(@NotBlank @Email @Size(max = 254) String providerEmail, Set<@NotNull String> share) {
        InviteRequest {
            providerEmail = providerEmail == null ? null : providerEmail.strip().toLowerCase(Locale.ROOT);
            // Nothing beyond the reported issue unless the owner chooses it.
            share = share == null ? Set.of() : share;
        }
    }

    record InvitationView(UUID id, String providerEmail, List<String> share, InvitationStatus status,
            boolean live, Instant expiresAt) {
        static InvitationView of(ServiceInvitation i) {
            return new InvitationView(i.getId(), i.getProviderEmail(), i.getSharedFields(), i.getStatus(), i.live(),
                    i.getExpiresAt());
        }
    }

    private final RepairRepository repairs;
    private final ServiceInvitationRepository invitations;
    private final RepairRecords records;
    private final RepairWorkflow workflow;
    private final AssetAccess assets;
    private final AccessService access;
    private final AuditLogRepository audit;
    private final MailService mail;
    private final TransactionTemplate transaction;

    RepairController(RepairRepository repairs, ServiceInvitationRepository invitations, RepairRecords records,
            RepairWorkflow workflow, AssetAccess assets, AccessService access, AuditLogRepository audit,
            MailService mail, TransactionTemplate transaction) {
        this.repairs = repairs;
        this.invitations = invitations;
        this.records = records;
        this.workflow = workflow;
        this.assets = assets;
        this.access = access;
        this.audit = audit;
        this.mail = mail;
        this.transaction = transaction;
    }

    @GetMapping("/repairs")
    List<RepairRecords.RepairView> open(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return repairs.findOpen(workspaceId, RepairWorkflow.CLOSED).stream()
                .map(r -> RepairRecords.view(r, workspaceId))
                .toList();
    }

    @GetMapping("/assets/{assetId}/repairs")
    List<RepairRecords.RepairView> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return records.visible(assetId, workspaceId);
    }

    @PostMapping("/assets/{assetId}/repairs") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public RepairRecords.RepairView report(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody RepairRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body);
        var repair = new Repair(assetId, workspaceId, user.id());
        repair.describe(body);
        workflow.changed(asset, repair, user.id(), "repair.reported", "Repair reported");
        return RepairRecords.view(repair, workspaceId);
    }

    @PutMapping("/assets/{assetId}/repairs/{repairId}") @Transactional
    public RepairRecords.RepairView replace(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID repairId, @Valid @RequestBody RepairRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        check(body);
        var repair = own(repairId, assetId, workspaceId);
        if (body.version() != null && !body.version().equals(repair.getVersion())) {
            throw Errors.conflict("Someone else changed this repair. Reload it.");
        }
        audit.save(AuditLog.of("repair.updated", user.id()).workspace(workspaceId).target(repairId));
        repair.describe(body);
        workflow.changed(asset, repair, user.id(), "repair.updated", "Repair details updated");
        return RepairRecords.view(repair, workspaceId);
    }

    @PostMapping("/assets/{assetId}/repairs/{repairId}/status") @Transactional
    public RepairRecords.RepairView status(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID repairId, @Valid @RequestBody StatusRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var repair = own(repairId, assetId, workspaceId);
        move(asset, repair, user.id(), body.status());
        return RepairRecords.view(repair, workspaceId);
    }

    /** Answers a proposal that is waiting for approval. */
    @PostMapping("/assets/{assetId}/repairs/{repairId}/approval") @Transactional
    public RepairRecords.RepairView decide(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID repairId, @Valid @RequestBody Decision body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var repair = own(repairId, assetId, workspaceId);
        if (repair.getStatus() != RepairStatus.AWAITING_APPROVAL) {
            throw Errors.conflict("Nothing is waiting for approval");
        }
        move(asset, repair, user.id(), body.approved() ? RepairStatus.IN_PROGRESS : RepairStatus.REJECTED);
        return RepairRecords.view(repair, workspaceId);
    }

    /** Accepts the finished work a provider submitted, or sends it back. */
    @PostMapping("/assets/{assetId}/repairs/{repairId}/review") @Transactional
    public RepairRecords.RepairView review(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID repairId, @Valid @RequestBody Decision body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        var repair = own(repairId, assetId, workspaceId);
        if (repair.getStatus() != RepairStatus.COMPLETED
                || repair.getVerification() != VerificationStatus.PROVIDER_SUBMITTED) {
            throw Errors.conflict("Nothing is waiting for review");
        }
        if (body.approved()) repair.approveSubmission(invitations.approvalLevel(repairId));
        else repair.reopen();
        workflow.changed(asset, repair, user.id(), body.approved() ? "repair.approved" : "repair.reopened",
                body.approved() ? "Service record approved by owner" : "Repair reopened");
        return RepairRecords.view(repair, workspaceId);
    }

    @RateLimited
    @PostMapping("/assets/{assetId}/repairs/{repairId}/invitations") @ResponseStatus(HttpStatus.CREATED)
    InvitationView invite(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID repairId, @Valid @RequestBody InviteRequest body) {
        assets.requireActive(user.id(), workspaceId, assetId, Permission.MANAGE_ASSETS);
        if (!SHAREABLE.containsAll(body.share())) throw Errors.badRequest("Shareable fields are " + SHAREABLE);
        var invitation = transaction.execute(status -> {
            if (own(repairId, assetId, workspaceId).getStatus().closed()) {
                throw Errors.conflict("This repair is closed");
            }
            invitations.findByRepairIdOrderByCreatedAtDesc(repairId).stream()
                    .filter(i -> i.getStatus() == InvitationStatus.PENDING && !i.live())
                    .forEach(ServiceInvitation::cancel);
            invitations.flush();
            // A second live invitation for the repair hits a unique index and becomes 409.
            var created = invitations.saveAndFlush(new ServiceInvitation(repairId, body.providerEmail(),
                    body.share().stream().sorted().toList(), user.id(), Instant.now().plus(Duration.ofDays(7))));
            audit.save(AuditLog.of("service.invited", user.id()).workspace(workspaceId).target(repairId));
            return created;
        });
        mail.send(body.providerEmail(), "A service request on AssetCare",
                "Sign in with this email address to see the request and accept or decline it within 7 days.\n"
                        + mail.link("service-jobs", invitation.getId().toString()));
        return InvitationView.of(invitation);
    }

    @GetMapping("/assets/{assetId}/repairs/{repairId}/invitations")
    List<InvitationView> invitations(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID repairId) {
        assets.require(user.id(), workspaceId, assetId, Permission.MANAGE_ASSETS);
        own(repairId, assetId, workspaceId);
        return invitations.findByRepairIdOrderByCreatedAtDesc(repairId).stream().map(InvitationView::of).toList();
    }

    /** Ends the provider's access at once. */
    @PostMapping("/assets/{assetId}/repairs/{repairId}/invitations/{invitationId}/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void revoke(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID repairId, @PathVariable UUID invitationId) {
        assets.require(user.id(), workspaceId, assetId, Permission.MANAGE_ASSETS);
        own(repairId, assetId, workspaceId);
        invitations.findById(invitationId)
                .filter(i -> i.getRepairId().equals(repairId))
                .orElseThrow(() -> Errors.notFound("Invitation not found"))
                .cancel();
        audit.save(AuditLog.of("service.revoked", user.id()).workspace(workspaceId).target(repairId));
    }

    private void move(Asset asset, Repair repair, UUID actorId, RepairStatus target) {
        repair.moveTo(target);
        workflow.changed(asset, repair, actorId, "repair.status_changed",
                "Repair " + target.name().toLowerCase(Locale.ROOT).replace('_', ' '));
    }

    private Repair own(UUID repairId, UUID assetId, UUID workspaceId) {
        return repairs.findByIdAndAssetIdAndWorkspaceId(repairId, assetId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Repair not found"));
    }

    private static void check(RepairRequest r) {
        if ((r.labourCost() != null || r.partsCost() != null) && r.currency() == null) {
            throw Errors.badRequest("A cost needs a currency");
        }
    }
}
