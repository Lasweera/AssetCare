package com.assetcare.integration;

import com.assetcare.asset.AssetDetails;
import com.assetcare.asset.AssetIntake;
import com.assetcare.asset.Timeline;
import com.assetcare.common.Errors;
import com.assetcare.common.RateLimited;
import com.assetcare.common.Text;
import com.assetcare.mail.MailService;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * A retailer fills in what it sold; the customer checks it and adds it to their own workspace.
 * The sender is whoever holds the account: AssetCare does not verify that they are a retailer.
 */
@RestController
@RequestMapping("/api/v1")
class HandoverController {
    record NewHandover(
            @NotBlank @Email @Size(max = 254) String recipientEmail,
            @NotBlank @Size(max = 160) String name,
            @Size(max = 120) String brand,
            @Size(max = 120) String model,
            @Size(max = 120) String serialNumber,
            @PastOrPresent LocalDate purchasedOn,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal price,
            @Pattern(regexp = "[A-Z]{3}") String currency,
            @Size(max = 80) String invoiceNumber,
            @Min(1) @Max(600) Integer warrantyMonths) {
        NewHandover {
            recipientEmail = recipientEmail == null ? null : recipientEmail.strip().toLowerCase(Locale.ROOT);
            name = Text.clean(name);
            brand = Text.clean(brand);
            model = Text.clean(model);
            serialNumber = Text.clean(serialNumber);
            invoiceNumber = Text.clean(invoiceNumber);
        }
    }

    record Sent(UUID id, String recipientEmail, String name, String serialNumber, String status,
            OffsetDateTime expiresAt) {}

    record Offer(UUID id, String senderName, String senderEmail, String name, String brand, String model,
            String serialNumber, LocalDate purchasedOn, BigDecimal price, String currency, String invoiceNumber,
            Integer warrantyMonths, OffsetDateTime expiresAt) {}

    record AcceptRequest(@NotNull UUID workspaceId) {}

    private static final String OFFERS = """
            select h.id, w.name as sender_name, u.email as sender_email, h.name, h.brand, h.model,
                h.serial_number, h.purchased_on, h.price, h.currency, h.invoice_number, h.warranty_months,
                h.expires_at
            from handover h join workspace w on w.id = h.workspace_id join users u on u.id = h.created_by_id
            where h.recipient_email = :email and h.status = 'PENDING' and h.expires_at > now()""";

    private final JdbcClient db;
    private final AccessService access;
    private final AssetIntake assets;
    private final Timeline timeline;
    private final MailService mail;

    HandoverController(JdbcClient db, AccessService access, AssetIntake assets, Timeline timeline, MailService mail) {
        this.db = db;
        this.access = access;
        this.assets = assets;
        this.timeline = timeline;
        this.mail = mail;
    }

    @RateLimited
    @PostMapping("/workspaces/{workspaceId}/handovers") @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> send(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody NewHandover h) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        if (h.price() != null && h.currency() == null) throw Errors.badRequest("A price needs a currency");
        var id = db.sql("""
                insert into handover (workspace_id, created_by_id, recipient_email, name, brand, model,
                    serial_number, purchased_on, price, currency, invoice_number, warranty_months, expires_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id""")
                .params(workspaceId, user.id(), h.recipientEmail(), h.name(), h.brand(), h.model(),
                        h.serialNumber(), h.purchasedOn(), h.price(), h.currency(), h.invoiceNumber(),
                        h.warrantyMonths(), OffsetDateTime.now(ZoneOffset.UTC).plusDays(30))
                .query(UUID.class).single();
        mail.send(h.recipientEmail(), "Register your purchase on AssetCare",
                "Sign in with this email address to check the details and add the item. "
                        + "If you did not buy it, reject it.\n" + mail.link("handovers", id.toString()));
        return Map.of("id", id);
    }

    @GetMapping("/workspaces/{workspaceId}/handovers")
    List<Sent> sent(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        return db.sql("""
                select id, recipient_email, name, serial_number, status, expires_at from handover
                where workspace_id = ? order by created_at desc limit 500""")
                .param(workspaceId).query(Sent.class).list();
    }

    @PostMapping("/workspaces/{workspaceId}/handovers/{id}/cancel") @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId, @PathVariable UUID id) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        if (db.sql("update handover set status = 'CANCELLED' where id = ? and workspace_id = ? and status = 'PENDING'")
                .params(id, workspaceId).update() == 0) {
            throw Errors.notFound("Nothing to cancel");
        }
    }

    @GetMapping("/handovers")
    List<Offer> incoming(@AuthenticationPrincipal AuthUser user) {
        return db.sql(OFFERS + " order by h.created_at desc")
                .param("email", user.email()).query(Offer.class).list();
    }

    /** Creates the asset, its purchase and warranty in the recipient's workspace, all or nothing. */
    @PostMapping("/handovers/{id}/accept") @Transactional
    public Map<String, UUID> accept(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody AcceptRequest body) {
        var workspaceId = body.workspaceId();
        access.require(user.id(), workspaceId, Permission.WRITE_ASSETS);
        var offer = close(user, id, "ACCEPTED");
        var asset = assets.register(user.id(), workspaceId, new AssetDetails(offer.name(), null, null,
                offer.brand(), null, offer.model(), offer.serialNumber(), null, null, null, null, null, null, null, null, null, null, null, null, null));
        db.sql("""
                insert into purchase (asset_id, workspace_id, purchased_on, price, currency, vendor, invoice_number, created_by_id)
                values (?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(asset.getId(), workspaceId, offer.purchasedOn(), offer.price(), offer.currency(),
                        offer.senderName(), offer.invoiceNumber(), user.id())
                .update();
        timeline.add(asset, user.id(), "purchase.recorded", "Purchase details from " + offer.senderName(), null);
        if (offer.warrantyMonths() != null) {
            var starts = offer.purchasedOn() != null ? offer.purchasedOn() : LocalDate.now(ZoneOffset.UTC);
            db.sql("""
                    insert into warranty (asset_id, workspace_id, name, provider, type, starts_on, ends_on)
                    values (?, ?, 'Retailer warranty', ?, 'RETAILER', ?, ?)""")
                    .params(asset.getId(), workspaceId, offer.senderName(), starts,
                            starts.plusMonths(offer.warrantyMonths()))
                    .update();
            timeline.add(asset, user.id(), "warranty.added", "Warranty added: Retailer warranty", null);
        }
        return Map.of("workspaceId", workspaceId, "assetId", asset.getId());
    }

    @PostMapping("/handovers/{id}/reject") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void reject(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        close(user, id, "REJECTED");
    }

    /** Only the invited email can answer, and only once. */
    private Offer close(AuthUser user, UUID id, String status) {
        var offer = db.sql(OFFERS + " and h.id = :id for update of h")
                .param("email", user.email()).param("id", id).query(Offer.class).optional()
                .orElseThrow(() -> Errors.notFound("Nothing is waiting for you here"));
        db.sql("update handover set status = ? where id = ?").params(status, id).update();
        return offer;
    }
}
