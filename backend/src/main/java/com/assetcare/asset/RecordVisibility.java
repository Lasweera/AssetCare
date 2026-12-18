package com.assetcare.asset;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Whose records a workspace may read. Writing is always limited to its own. */
@Service
public class RecordVisibility {
    private final RecordGrantRepository grants;

    RecordVisibility(RecordGrantRepository grants) {
        this.grants = grants;
    }

    /** The workspace itself, plus earlier owners who shared this category with it. */
    public Set<UUID> sources(UUID assetId, UUID workspaceId, RecordCategory category) {
        var sources = new HashSet<>(grants.findSources(assetId, workspaceId, category));
        sources.add(workspaceId);
        return sources;
    }

    /** Passes on the sender's own records, and any the sender had itself received, in each chosen category. */
    public void share(UUID assetId, UUID from, UUID to, Set<RecordCategory> categories, UUID transferId) {
        for (var category : categories) {
            for (var source : sources(assetId, from, category)) {
                if (!source.equals(to) && !grants.existsByAssetIdAndSourceWorkspaceIdAndRecipientWorkspaceIdAndCategory(
                        assetId, source, to, category)) {
                    grants.save(new RecordGrant(assetId, source, to, category, transferId));
                }
            }
        }
    }
}
