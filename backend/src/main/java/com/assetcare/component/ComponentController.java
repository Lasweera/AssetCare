package com.assetcare.component;

import com.assetcare.asset.AssetAccess;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import java.time.LocalDate;
import java.util.List;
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
@RequestMapping("/api/v1/workspaces/{workspaceId}/assets/{assetId}/components")
class ComponentController {
    record InstallRequest(@NotNull @Valid ComponentRecords.NewComponent component, UUID replacesId) {}

    record RemoveRequest(@PastOrPresent LocalDate removedOn) {}

    private final ComponentRecords records;
    private final AssetAccess assets;

    ComponentController(ComponentRecords records, AssetAccess assets) {
        this.records = records;
        this.assets = assets;
    }

    @GetMapping
    List<ComponentRecords.ComponentView> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID assetId) {
        assets.require(user.id(), workspaceId, assetId, Permission.READ_ASSETS);
        return records.visible(assetId, workspaceId);
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    List<ComponentRecords.ComponentView> install(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID workspaceId, @PathVariable UUID assetId, @Valid @RequestBody InstallRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        records.install(asset, user.id(), body.component(), body.replacesId(), null);
        return records.visible(assetId, workspaceId);
    }

    @PostMapping("/{componentId}/remove") @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId, @PathVariable UUID assetId,
            @PathVariable UUID componentId, @Valid @RequestBody RemoveRequest body) {
        var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        records.remove(asset, user.id(), componentId, body.removedOn());
    }
}
