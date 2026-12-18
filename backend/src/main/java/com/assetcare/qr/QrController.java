package com.assetcare.qr;

import com.assetcare.asset.AssetAccess;
import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.AppProperties;
import com.assetcare.common.Errors;
import com.assetcare.common.Tokens;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/assets/{assetId}/qr-codes")
class QrController {
    /** The only fields a public passport can ever show. */
    static final Set<String> SHAREABLE = Set.of("name", "brand", "model", "category", "condition", "warranty",
            "history");

    record ShareRequest(
            @NotNull Boolean publicView,
            @Size(max = 7) List<@NotNull String> publicFields,
            @Future Instant expiresAt) {
        ShareRequest {
            publicFields = publicFields == null ? List.of() : publicFields;
        }
    }

    record QrView(UUID id, String url, boolean publicView, List<String> publicFields, Instant expiresAt,
            Instant revokedAt, Instant createdAt) {}

    private final QrCodeRepository codes;
    private final AssetAccess assets;
    private final AuditLogRepository audit;
    private final AppProperties properties;

    QrController(QrCodeRepository codes, AssetAccess assets, AuditLogRepository audit, AppProperties properties) {
        this.codes = codes;
        this.assets = assets;
        this.audit = audit;
        this.properties = properties;
    }

    @GetMapping
    List<QrView> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return codes.findByAssetIdOrderByCreatedAt(assetId).stream().map(this::view).toList();
    }

    /** A private code needs edit rights. Anything public needs the right to share. */
    @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
    public QrView create(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody ShareRequest body) {
        var needed = body.publicView() ? Permission.MANAGE_ASSETS : Permission.WRITE_ASSETS;
        assets.requireActive(user.id(), workspaceId, assetId, needed);
        var code = new QrCode(assetId, Tokens.random());
        apply(code, body);
        codes.saveAndFlush(code);
        audit.save(AuditLog.of(body.publicView() ? "qr.created_public" : "qr.created", user.id())
                .workspace(workspaceId).target(code.getId()));
        return view(code);
    }

    /** Changes what a printed code shows, without reprinting it. */
    @PutMapping("/{qrId}") @Transactional
    public QrView update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID qrId, @Valid @RequestBody ShareRequest body) {
        assets.requireActive(user.id(), workspaceId, assetId, Permission.MANAGE_ASSETS);
        var code = find(qrId, assetId);
        if (!code.isUsable()) throw Errors.conflict("This code is revoked or expired");
        apply(code, body);
        audit.save(AuditLog.of(body.publicView() ? "qr.made_public" : "qr.made_private", user.id())
                .workspace(workspaceId).target(qrId));
        return view(code);
    }

    @DeleteMapping("/{qrId}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    public void revoke(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID qrId) {
        assets.require(user.id(), workspaceId, assetId, Permission.MANAGE_ASSETS);
        find(qrId, assetId).revoke();
        audit.save(AuditLog.of("qr.revoked", user.id()).workspace(workspaceId).target(qrId));
    }

    @GetMapping(path = "/{qrId}/image", produces = MediaType.IMAGE_PNG_VALUE)
    byte[] image(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @PathVariable UUID qrId,
            @RequestParam(defaultValue = "400") int size) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        if (size < 100 || size > 2000) throw Errors.badRequest("size must be 100 to 2000 pixels");
        return QrImage.png(url(find(qrId, assetId)), size);
    }

    private QrCode find(UUID qrId, UUID assetId) {
        return codes.findByIdAndAssetId(qrId, assetId).orElseThrow(() -> Errors.notFound("QR code not found"));
    }

    private static void apply(QrCode code, ShareRequest body) {
        if (!SHAREABLE.containsAll(body.publicFields())) {
            throw Errors.badRequest("publicFields may only contain " + String.join(", ", SHAREABLE));
        }
        code.share(body.publicView(), body.publicView() ? body.publicFields() : List.of(), body.expiresAt());
    }

    private String url(QrCode code) {
        return properties.webOrigin() + "/p/" + code.getToken();
    }

    private QrView view(QrCode code) {
        return new QrView(code.getId(), url(code), code.isPublicView(), code.getPublicFields(), code.getExpiresAt(),
                code.getRevokedAt(), code.getCreatedAt());
    }
}
