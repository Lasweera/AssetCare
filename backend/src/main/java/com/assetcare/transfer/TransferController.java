package com.assetcare.transfer;

import com.assetcare.asset.RecordCategory;
import com.assetcare.common.RateLimited;
import com.assetcare.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class TransferController {
    record StartRequest(
            @NotBlank @Email @Size(max = 254) String recipientEmail,
            Set<@NotNull RecordCategory> share,
            /** Single photographs to pass on, when not all of them. */
            Set<@NotNull UUID> photoIds) {
        StartRequest {
            recipientEmail = recipientEmail == null ? null : recipientEmail.strip().toLowerCase(Locale.ROOT);
            // Nothing is shared unless the owner chooses it.
            share = share == null ? Set.of() : share;
            photoIds = photoIds == null ? Set.of() : photoIds;
        }
    }

    record AcceptRequest(@NotNull UUID workspaceId) {}

    private final TransferService service;

    TransferController(TransferService service) {
        this.service = service;
    }

    @RateLimited
    @PostMapping("/workspaces/{workspaceId}/assets/{assetId}/transfers") @ResponseStatus(HttpStatus.CREATED)
    TransferService.TransferView start(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId, @Valid @RequestBody StartRequest body) {
        return service.start(user.id(), workspaceId, assetId, body.recipientEmail(), body.share(), body.photoIds());
    }

    @GetMapping("/workspaces/{workspaceId}/assets/{assetId}/transfers")
    List<TransferService.TransferView> history(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId) {
        return service.history(user.id(), workspaceId, assetId);
    }

    @PostMapping("/workspaces/{workspaceId}/assets/{assetId}/transfers/{transferId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId, @PathVariable UUID assetId,
            @PathVariable UUID transferId) {
        service.cancel(user.id(), workspaceId, assetId, transferId);
    }

    @GetMapping("/transfers")
    List<TransferService.IncomingView> incoming(@AuthenticationPrincipal AuthUser user) {
        return service.incoming(user);
    }

    @PostMapping("/transfers/{transferId}/accept")
    Map<String, UUID> accept(@AuthenticationPrincipal AuthUser user, @PathVariable UUID transferId,
            @Valid @RequestBody AcceptRequest body) {
        var assetId = service.accept(user, transferId, body.workspaceId());
        return Map.of("workspaceId", body.workspaceId(), "assetId", assetId);
    }

    @PostMapping("/transfers/{transferId}/reject") @ResponseStatus(HttpStatus.NO_CONTENT)
    void reject(@AuthenticationPrincipal AuthUser user, @PathVariable UUID transferId) {
        service.reject(user, transferId);
    }
}
