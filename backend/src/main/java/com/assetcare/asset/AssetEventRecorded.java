package com.assetcare.asset;

import java.time.Instant;
import java.util.UUID;

/** Published inside the transaction that records a timeline entry. */
public record AssetEventRecorded(UUID eventId, UUID assetId, UUID workspaceId, String type, Instant occurredAt) {}
