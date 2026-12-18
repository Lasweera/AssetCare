package com.assetcare.asset;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;

@Entity
public class OwnershipPeriod {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    private UUID workspaceId;
    private Instant startedAt = Instant.now();
    private Instant endedAt;
    private UUID transferId;
    private String assetName;

    protected OwnershipPeriod() {}

    OwnershipPeriod(UUID assetId, UUID workspaceId, UUID transferId) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
        this.transferId = transferId;
    }

    void end(String name) {
        endedAt = Instant.now();
        assetName = name;
    }

    public UUID getAssetId() { return assetId; }
    public String getAssetName() { return assetName; }
    public UUID getWorkspaceId() { return workspaceId; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getEndedAt() { return endedAt; }
}
