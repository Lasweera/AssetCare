package com.assetcare.repair;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetCatalog;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.component.ComponentRecords;
import com.assetcare.document.DocumentIntake;
import com.assetcare.document.DocumentType;
import com.assetcare.document.DocumentView;
import com.assetcare.mail.MailService;
import com.assetcare.security.AuthUser;
import com.assetcare.user.UserRepository;
import com.assetcare.workspace.InvitationStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The service provider's side. Access comes only from an accepted invitation, covers one repair and the fields
 * the owner chose, and ends when the repair closes, the invitation is revoked or the asset changes hands.
 */
@RestController
@RequestMapping("/api/v1/service-jobs")
class ServiceJobController {
    record Money(
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal labourCost,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal partsCost,
            @Pattern(regexp = "[A-Z]{3}") String currency) {}

    record Diagnosis(
            @NotBlank @Size(max = 4000) String diagnosis,
            @NotBlank @Size(max = 160) String providerName,
            @Size(max = 160) String technician,
            @NotNull @Valid Money estimate) {
        Diagnosis {
            diagnosis = Text.clean(diagnosis);
            providerName = Text.clean(providerName);
            technician = Text.clean(technician);
        }
    }

    record Part(@NotNull @Valid ComponentRecords.NewComponent component, UUID replacesId) {}

    record Completion(
            @NotBlank @Size(max = 4000) String actions,
            @NotNull @Valid Money cost,
            @Size(max = 30) List<@NotNull @Valid Part> parts) {
        Completion {
            actions = Text.clean(actions);
            parts = parts == null ? List.of() : parts;
        }
    }

    record JobSummary(UUID invitationId, InvitationStatus status, String issue, String assetName, String ownerName,
            Instant expiresAt) {}

    record AssetFacts(String name, String brand, String manufacturer, String model, String serialNumber) {}

    record PastRepair(String issue, String actions, String completedOn) {}

    record Job(UUID invitationId, String issue, String description, RepairStatus status, String diagnosis,
            String actions, BigDecimal labourCost, BigDecimal partsCost, String currency, AssetFacts asset,
            List<PastRepair> repairHistory, List<ComponentRecords.ComponentView> components) {}

    private record Opened(ServiceInvitation invitation, Repair repair, Asset asset) {}

    private final ServiceInvitationRepository invitations;
    private final RepairRepository repairs;
    private final RepairRecords records;
    private final RepairWorkflow workflow;
    private final ComponentRecords components;
    private final DocumentIntake documents;
    private final AssetCatalog catalog;
    private final UserRepository users;
    private final MailService mail;
    private final TransactionTemplate transaction;

    ServiceJobController(ServiceInvitationRepository invitations, RepairRepository repairs, RepairRecords records,
            RepairWorkflow workflow, ComponentRecords components, DocumentIntake documents, AssetCatalog catalog,
            UserRepository users, MailService mail, TransactionTemplate transaction) {
        this.invitations = invitations;
        this.repairs = repairs;
        this.records = records;
        this.workflow = workflow;
        this.components = components;
        this.documents = documents;
        this.catalog = catalog;
        this.users = users;
        this.mail = mail;
        this.transaction = transaction;
    }

    @GetMapping
    List<JobSummary> mine(@AuthenticationPrincipal AuthUser user) {
        return invitations.findByProviderEmailAndStatusInOrderByCreatedAtDesc(user.email(),
                        List.of(InvitationStatus.PENDING, InvitationStatus.ACCEPTED)).stream()
                .filter(i -> i.live() && (i.getStatus() == InvitationStatus.PENDING
                        || user.id().equals(i.getAcceptedById())))
                .flatMap(i -> open(i).stream())
                .map(o -> new JobSummary(o.invitation().getId(), o.invitation().getStatus(), o.repair().getIssue(),
                        o.asset().getName(),
                        users.findById(o.invitation().getInvitedById()).orElseThrow().getDisplayName(),
                        o.invitation().getExpiresAt()))
                .toList();
    }

    @PostMapping("/{invitationId}/accept")
    Job accept(@AuthenticationPrincipal AuthUser user, @PathVariable UUID invitationId) {
        transaction.executeWithoutResult(status -> pending(user, invitationId).invitation().accept(user.id()));
        return view(user, invitationId);
    }

    @PostMapping("/{invitationId}/reject") @ResponseStatus(HttpStatus.NO_CONTENT)
    void reject(@AuthenticationPrincipal AuthUser user, @PathVariable UUID invitationId) {
        transaction.executeWithoutResult(status -> pending(user, invitationId).invitation().reject());
    }

    @GetMapping("/{invitationId}")
    Job view(@AuthenticationPrincipal AuthUser user, @PathVariable UUID invitationId) {
        var opened = accepted(user, invitationId);
        var repair = opened.repair();
        var asset = opened.asset();
        var shared = opened.invitation().getSharedFields();
        var facts = new AssetFacts(asset.getName(), shared.contains("brand") ? asset.getBrand() : null,
                shared.contains("manufacturer") ? asset.getManufacturer() : null,
                shared.contains("model") ? asset.getModel() : null,
                shared.contains("serialNumber") ? asset.getSerialNumber() : null);
        var history = !shared.contains("repairHistory") ? null
                : records.visible(asset.getId(), repair.getWorkspaceId()).stream()
                        .filter(r -> r.status() == RepairStatus.COMPLETED)
                        .map(r -> new PastRepair(r.issue(), r.actions(), String.valueOf(r.completedOn())))
                        .toList();
        var parts = !shared.contains("components") ? null
                : components.visible(asset.getId(), repair.getWorkspaceId());
        return new Job(invitationId, repair.getIssue(), repair.getDescription(), repair.getStatus(),
                repair.getDiagnosis(), repair.getActions(), repair.getLabourCost(), repair.getPartsCost(),
                repair.getCurrency(), facts, history, parts);
    }

    /** Sends findings and an estimate to the owner for approval. */
    @PostMapping("/{invitationId}/diagnosis")
    Job diagnose(@AuthenticationPrincipal AuthUser user, @PathVariable UUID invitationId,
            @Valid @RequestBody Diagnosis body) {
        check(body.estimate());
        var opened = transaction.execute(status -> {
            var job = accepted(user, invitationId);
            var repair = job.repair();
            // Walks the same steps an owner would, so the status rules hold.
            if (repair.getStatus() != RepairStatus.DIAGNOSED) repair.moveTo(RepairStatus.DIAGNOSED);
            repair.moveTo(RepairStatus.AWAITING_APPROVAL);
            var money = body.estimate();
            repair.diagnosed(body.diagnosis(), body.providerName(), body.technician(), money.labourCost(),
                    money.partsCost(), money.currency());
            workflow.changed(job.asset(), repair, user.id(), "repair.diagnosed", "Diagnosis submitted by provider");
            return job;
        });
        notifyOwner(opened, "A repair estimate is waiting for your approval");
        return view(user, invitationId);
    }

    /** Only approved work can be completed. The owner then reviews what was submitted. */
    @PostMapping("/{invitationId}/complete") @ResponseStatus(HttpStatus.NO_CONTENT)
    void complete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID invitationId,
            @Valid @RequestBody Completion body) {
        check(body.cost());
        var opened = transaction.execute(status -> {
            var job = accepted(user, invitationId);
            var repair = job.repair();
            var seesParts = job.invitation().getSharedFields().contains("components");
            repair.moveTo(RepairStatus.COMPLETED);
            repair.workDone(body.actions(), body.cost().labourCost(), body.cost().partsCost(), body.cost().currency());
            for (var part : body.parts()) {
                if (part.replacesId() != null && !seesParts) throw Errors.badRequest("Components are not shared");
                components.install(job.asset(), user.id(), part.component(), part.replacesId(), repair.getId());
            }
            workflow.changed(job.asset(), repair, user.id(), "repair.completed", "Work completed by provider");
            return job;
        });
        notifyOwner(opened, "A completed repair is waiting for your review");
    }

    /** Service reports, invoices and photos, filed against the repair in the owner's records. */
    @PostMapping(path = "/{invitationId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    DocumentView upload(@AuthenticationPrincipal AuthUser user, @PathVariable UUID invitationId,
            @RequestPart("file") MultipartFile file, @RequestParam DocumentType type,
            @RequestParam(required = false) String title) {
        var job = accepted(user, invitationId);
        if (type != DocumentType.SERVICE_REPORT && type != DocumentType.INVOICE && type != DocumentType.PHOTO) {
            throw Errors.badRequest("Upload a SERVICE_REPORT, INVOICE or PHOTO");
        }
        return documents.add(job.asset(), user.id(), file, type, title, null, job.repair().getId());
    }

    private Opened pending(AuthUser user, UUID invitationId) {
        return mineOnly(user, invitationId, InvitationStatus.PENDING);
    }

    private Opened accepted(AuthUser user, UUID invitationId) {
        var opened = mineOnly(user, invitationId, InvitationStatus.ACCEPTED);
        if (!user.id().equals(opened.invitation().getAcceptedById())) throw notFound();
        return opened;
    }

    private Opened mineOnly(AuthUser user, UUID invitationId, InvitationStatus status) {
        return invitations.findById(invitationId)
                .filter(i -> i.getProviderEmail().equals(user.email()) && i.getStatus() == status && i.live())
                .flatMap(this::open)
                .orElseThrow(ServiceJobController::notFound);
    }

    /** Empty once the repair is closed or the asset has left the owner who invited. */
    private Optional<Opened> open(ServiceInvitation invitation) {
        return repairs.findById(invitation.getRepairId())
                .filter(r -> !r.getStatus().closed())
                .flatMap(r -> catalog.find(r.getAssetId())
                        .filter(a -> a.getWorkspaceId().equals(r.getWorkspaceId()) && !a.isArchived())
                        .map(a -> new Opened(invitation, r, a)));
    }

    private static RuntimeException notFound() {
        return Errors.notFound("Service request not found");
    }

    private static void check(Money money) {
        if ((money.labourCost() != null || money.partsCost() != null) && money.currency() == null) {
            throw Errors.badRequest("A cost needs a currency");
        }
    }

    private void notifyOwner(Opened job, String subject) {
        users.findById(job.invitation().getInvitedById())
                .ifPresent(u -> mail.send(u.getEmail(), subject, subject + ": " + job.repair().getIssue()));
    }
}
