package com.assetcare.asset;

import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
public class Timeline {
    private static final List<String> MILESTONES = List.of("asset.registered", "ownership.transferred");

    private final AssetEventRepository events;
    private final RecordVisibility visibility;
    private final ApplicationEventPublisher publisher;

    Timeline(AssetEventRepository events, RecordVisibility visibility, ApplicationEventPublisher publisher) {
        this.events = events;
        this.visibility = visibility;
        this.publisher = publisher;
    }

    /** Call inside the transaction that makes the change being recorded. */
    public void add(Asset asset, UUID actorId, String type, String summary, UUID recordId) {
        publish(events.saveAndFlush(new AssetEvent(asset.getId(), asset.getWorkspaceId(), actorId, type, summary, recordId)));
    }

    /** For entries about a record that a service provider may have written. */
    public void add(Asset asset, UUID actorId, String type, String summary, UUID recordId,
            VerificationStatus verification) {
        var event = new AssetEvent(asset.getId(), asset.getWorkspaceId(), actorId, type, summary, recordId);
        if (verification != VerificationStatus.OWNER_REPORTED) event.submittedByProvider(verification);
        publish(events.saveAndFlush(event));
    }

    private void publish(AssetEvent e) {
        publisher.publishEvent(new AssetEventRecorded(
                e.getId(), e.getAssetId(), e.getWorkspaceId(), e.getType(), e.getOccurredAt()));
    }

    /** Newest first. The caller must already have checked access to the asset. */
    public Page<AssetEvent> visible(Asset asset, int page, int size) {
        return visible(asset, "", page, size);
    }

    /** Only the entries whose type starts with the prefix, such as "repair."; empty for all of them. */
    public Page<AssetEvent> visible(Asset asset, String prefix, int page, int size) {
        var id = asset.getId();
        var workspace = asset.getWorkspaceId();
        return events.findVisible(id, workspace, MILESTONES,
                visibility.sources(id, workspace, RecordCategory.PURCHASE),
                visibility.sources(id, workspace, RecordCategory.WARRANTY),
                visibility.sources(id, workspace, RecordCategory.REPAIR),
                visibility.sources(id, workspace, RecordCategory.MAINTENANCE),
                visibility.sources(id, workspace, RecordCategory.INSPECTION),
                visibility.sources(id, workspace, RecordCategory.COMPONENT),
                prefix, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "occurredAt", "createdAt")));
    }
}
