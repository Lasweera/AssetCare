package com.assetcare.transfer;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetAccess;
import com.assetcare.asset.AssetCatalog;
import com.assetcare.asset.OwnershipHistory;
import com.assetcare.asset.RecordCategory;
import com.assetcare.asset.RecordVisibility;
import com.assetcare.asset.Timeline;
import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.business.Custody;
import com.assetcare.common.Errors;
import com.assetcare.mail.MailService;
import com.assetcare.qr.QrPrivacy;
import com.assetcare.security.AuthUser;
import com.assetcare.user.UserRepository;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class TransferService {
    record TransferView(UUID id, String recipientEmail, Set<RecordCategory> share, TransferStatus status,
            Instant expiresAt, Instant respondedAt, Instant createdAt) {
        static TransferView of(OwnershipTransfer t) {
            var status = t.getStatus() == TransferStatus.PENDING && t.getExpiresAt().isBefore(Instant.now())
                    ? TransferStatus.EXPIRED : t.getStatus();
            return new TransferView(t.getId(), t.getRecipientEmail(), t.shared(), status, t.getExpiresAt(),
                    t.getRespondedAt(), t.getCreatedAt());
        }
    }

    record IncomingView(UUID id, String publicCode, String assetName, String brand, String model, String senderName,
            String senderEmail, Set<RecordCategory> share, Instant expiresAt) {}

    private final TransferRepository transfers;
    private final AssetAccess assets;
    private final AssetCatalog catalog;
    private final AccessService access;
    private final RecordVisibility visibility;
    private final OwnershipHistory ownership;
    private final QrPrivacy qrCodes;
    private final Custody custody;
    private final Timeline timeline;
    private final UserRepository users;
    private final AuditLogRepository audit;
    private final MailService mail;
    private final TransactionTemplate transaction;

    private final org.springframework.jdbc.core.simple.JdbcClient db;

    TransferService(org.springframework.jdbc.core.simple.JdbcClient db, TransferRepository transfers, AssetAccess assets, AssetCatalog catalog, AccessService access,
            RecordVisibility visibility, OwnershipHistory ownership, QrPrivacy qrCodes, Custody custody, Timeline timeline,
            UserRepository users, AuditLogRepository audit, MailService mail, TransactionTemplate transaction) {
        this.db = db;
        this.transfers = transfers;
        this.assets = assets;
        this.catalog = catalog;
        this.access = access;
        this.visibility = visibility;
        this.ownership = ownership;
        this.qrCodes = qrCodes;
        this.custody = custody;
        this.timeline = timeline;
        this.users = users;
        this.audit = audit;
        this.mail = mail;
        this.transaction = transaction;
    }

    TransferView start(UUID userId, UUID workspaceId, UUID assetId, String email, Set<RecordCategory> share,
            Set<UUID> photoIds) {
        assets.requireActive(userId, workspaceId, assetId, Permission.MANAGE_ASSETS);
        var transfer = transaction.execute(status -> {
            transfers.expire(assetId, TransferStatus.PENDING, TransferStatus.EXPIRED);
            // A second pending transfer for the asset hits a unique index and becomes 409.
            var created = transfers.saveAndFlush(new OwnershipTransfer(assetId, workspaceId, email, share, userId,
                    Instant.now().plus(Duration.ofDays(7))));
            for (var photo : photoIds) {
                // Only photographs of this asset that the sender can see.
                if (db.sql("""
                        insert into transfer_photo (transfer_id, document_id)
                        select ?, d.id from document d
                        where d.id = ? and d.asset_id = ? and d.type = 'PHOTO' and d.deleted_at is null
                            and (d.workspace_id = ? or exists (select 1 from photo_grant g
                                where g.document_id = d.id and g.recipient_workspace_id = ?))""")
                        .params(created.getId(), photo, assetId, workspaceId, workspaceId).update() == 0) {
                    throw Errors.badRequest("Choose photographs of this asset");
                }
            }
            audit.save(AuditLog.of("transfer.started", userId).workspace(workspaceId).target(created.getId()));
            return created;
        });
        mail.send(email, "An asset is being transferred to you on AssetCare",
                "Sign in with this email address to accept or reject it within 7 days. "
                        + "If you were not expecting it, reject it.\n" + mail.link("transfers", transfer.getId().toString()));
        return TransferView.of(transfer);
    }

    List<TransferView> history(UUID userId, UUID workspaceId, UUID assetId) {
        assets.require(userId, workspaceId, assetId, Permission.MANAGE_ASSETS);
        return transfers.findByAssetIdAndFromWorkspaceIdOrderByCreatedAtDesc(assetId, workspaceId).stream()
                .map(TransferView::of)
                .toList();
    }

    @Transactional
    public void cancel(UUID userId, UUID workspaceId, UUID assetId, UUID transferId) {
        assets.require(userId, workspaceId, assetId, Permission.MANAGE_ASSETS);
        transfers.findByIdAndAssetIdAndFromWorkspaceId(transferId, assetId, workspaceId)
                .orElseThrow(() -> Errors.notFound("Transfer not found"));
        close(transferId, TransferStatus.CANCELLED);
        audit.save(AuditLog.of("transfer.cancelled", userId).workspace(workspaceId).target(transferId));
    }

    List<IncomingView> incoming(AuthUser user) {
        return transfers.findIncoming(user.email(), TransferStatus.PENDING).stream()
                .map(t -> {
                    var asset = catalog.find(t.getAssetId()).orElseThrow();
                    var sender = users.findById(t.getInitiatedById()).orElseThrow();
                    return new IncomingView(t.getId(), asset.getPublicCode(), asset.getName(), asset.getBrand(),
                            asset.getModel(), sender.getDisplayName(), sender.getEmail(), t.shared(),
                            t.getExpiresAt());
                })
                .toList();
    }

    /** Everything happens in one transaction: the asset moves completely or not at all. */
    UUID accept(AuthUser user, UUID transferId, UUID targetWorkspaceId) {
        var moved = transaction.execute(status -> {
            var transfer = addressedTo(user, transferId);
            access.require(user.id(), targetWorkspaceId, Permission.MANAGE_ASSETS);
            var from = transfer.getFromWorkspaceId();
            if (from.equals(targetWorkspaceId)) throw Errors.badRequest("Choose a different workspace");
            var asset = catalog.find(transfer.getAssetId())
                    .filter(a -> a.getWorkspaceId().equals(from) && !a.isArchived())
                    .orElseThrow(() -> Errors.conflict("The asset is no longer available for transfer"));

            var categories = transfer.shared();
            var keepCategory = catalog.isDefaultCategory(asset.getCategoryId());
            var assetId = asset.getId();
            var initiator = transfer.getInitiatedById();
            transfer.acceptedInto(targetWorkspaceId);
            transfers.flush();
            close(transferId, TransferStatus.ACCEPTED);

            visibility.share(assetId, from, targetWorkspaceId, categories, transferId);
            // Photographs picked one by one, and, with all photographs, those the sender had been given.
            db.sql("""
                    insert into photo_grant (asset_id, recipient_workspace_id, document_id)
                    select :asset, :to, document_id from transfer_photo where transfer_id = :transfer
                    union
                    select :asset, :to, document_id from photo_grant
                    where asset_id = :asset and recipient_workspace_id = :from and :all
                    on conflict do nothing""")
                    .param("asset", assetId).param("to", targetWorkspaceId).param("from", from)
                    .param("transfer", transferId).param("all", categories.contains(RecordCategory.PHOTO)).update();
            custody.release(assetId);
            asset.transferTo(targetWorkspaceId, keepCategory);
            qrCodes.makeAllPrivate(assetId);
            ownership.start(assetId, targetWorkspaceId, transferId, asset.getName());
            timeline.add(asset, user.id(), "ownership.transferred", "Ownership transferred", transferId);
            audit.save(AuditLog.of("transfer.sent", initiator).workspace(from).target(transferId));
            audit.save(AuditLog.of("transfer.accepted", user.id()).workspace(targetWorkspaceId).target(transferId));
            return new Moved(assetId, initiator, asset);
        });
        notifySender(moved.initiator(), "Your transfer of " + moved.asset().getName() + " was accepted");
        return moved.assetId();
    }

    void reject(AuthUser user, UUID transferId) {
        var initiator = transaction.execute(status -> {
            var transfer = addressedTo(user, transferId);
            var sender = transfer.getInitiatedById();
            var from = transfer.getFromWorkspaceId();
            close(transferId, TransferStatus.REJECTED);
            audit.save(AuditLog.of("transfer.rejected", user.id()).workspace(from).target(transferId));
            return sender;
        });
        notifySender(initiator, "Your asset transfer was rejected");
    }

    private record Moved(UUID assetId, UUID initiator, Asset asset) {}

    /** Proof of being the recipient is signing in with the verified email it was sent to. */
    private OwnershipTransfer addressedTo(AuthUser user, UUID transferId) {
        return transfers.findById(transferId)
                .filter(t -> t.getRecipientEmail().equals(user.email()) && t.getStatus() == TransferStatus.PENDING
                        && t.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> Errors.notFound("Transfer not found"));
    }

    private void close(UUID transferId, TransferStatus status) {
        if (transfers.close(transferId, status, TransferStatus.PENDING) != 1) {
            throw Errors.conflict("This transfer can no longer be changed");
        }
    }

    private void notifySender(UUID userId, String subject) {
        users.findById(userId).ifPresent(u -> mail.send(u.getEmail(), subject, subject + "."));
    }
}
