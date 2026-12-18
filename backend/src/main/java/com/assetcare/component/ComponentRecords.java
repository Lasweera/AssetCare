package com.assetcare.component;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetCondition;
import com.assetcare.asset.RecordCategory;
import com.assetcare.asset.RecordVisibility;
import com.assetcare.asset.Timeline;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ComponentRecords {
    public record NewComponent(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 160) String manufacturer,
            @Size(max = 160) String model,
            @Size(max = 160) String serialNumber,
            AssetCondition condition,
            @PastOrPresent LocalDate installedOn) {
        public NewComponent {
            name = Text.clean(name);
            manufacturer = Text.clean(manufacturer);
            model = Text.clean(model);
            serialNumber = Text.clean(serialNumber);
        }
    }

    public record ComponentView(UUID id, String name, String manufacturer, String model, String serialNumber,
            AssetCondition condition, LocalDate installedOn, LocalDate removedOn, boolean current, UUID replacesId,
            UUID repairId, boolean fromPreviousOwner) {}

    private final ComponentRepository components;
    private final RecordVisibility visibility;
    private final Timeline timeline;

    ComponentRecords(ComponentRepository components, RecordVisibility visibility, Timeline timeline) {
        this.components = components;
        this.visibility = visibility;
        this.timeline = timeline;
    }

    /** The caller must already have checked access to the asset. */
    public List<ComponentView> visible(UUID assetId, UUID workspaceId) {
        var found = found(assetId, workspaceId);
        // A later owner cannot edit an inherited part, so being replaced also means no longer fitted.
        var replaced = found.stream().map(Component::getReplacesId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return found.stream()
                .map(c -> new ComponentView(c.getId(), c.getName(), c.getManufacturer(), c.getModel(),
                        c.getSerialNumber(), c.getCondition(), c.getInstalledOn(), c.getRemovedOn(),
                        c.getRemovedOn() == null && !replaced.contains(c.getId()), c.getReplacesId(),
                        c.getRepairId(), !c.getWorkspaceId().equals(workspaceId)))
                .toList();
    }

    public boolean isVisible(UUID componentId, UUID assetId, UUID workspaceId) {
        return found(assetId, workspaceId).stream().anyMatch(c -> c.getId().equals(componentId));
    }

    /** Fits a part, optionally in place of another. Both stay on record. */
    @Transactional
    public UUID install(Asset asset, UUID actorId, NewComponent body, UUID replacesId, UUID repairId) {
        var workspaceId = asset.getWorkspaceId();
        var on = body.installedOn() == null ? LocalDate.now(ZoneOffset.UTC) : body.installedOn();
        if (replacesId != null) {
            var current = visible(asset.getId(), workspaceId).stream()
                    .filter(c -> c.id().equals(replacesId) && c.current())
                    .findFirst()
                    .orElseThrow(() -> Errors.badRequest("That component is not currently fitted"));
            if (!current.fromPreviousOwner()) components.findById(replacesId).orElseThrow().remove(on);
        }
        var added = components.saveAndFlush(
                new Component(asset.getId(), workspaceId, body, replacesId, repairId));
        timeline.add(asset, actorId, replacesId == null ? "component.installed" : "component.replaced",
                (replacesId == null ? "Component installed: " : "Component replaced: ") + added.getName(),
                added.getId());
        return added.getId();
    }

    @Transactional
    public void remove(Asset asset, UUID actorId, UUID componentId, LocalDate on) {
        var component = components.findById(componentId)
                .filter(c -> c.getAssetId().equals(asset.getId()) && c.getWorkspaceId().equals(asset.getWorkspaceId())
                        && c.getRemovedOn() == null)
                .orElseThrow(() -> Errors.notFound("Component not found"));
        component.remove(on == null ? LocalDate.now(ZoneOffset.UTC) : on);
        timeline.add(asset, actorId, "component.removed", "Component removed: " + component.getName(), componentId);
    }

    private List<Component> found(UUID assetId, UUID workspaceId) {
        return components.findByAssetIdAndWorkspaceIdInOrderByCreatedAt(assetId,
                visibility.sources(assetId, workspaceId, RecordCategory.COMPONENT));
    }
}
