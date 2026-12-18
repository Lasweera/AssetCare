package com.assetcare.repair;

import java.util.Set;

public enum RepairStatus {
    REPORTED, AWAITING_INSPECTION, DIAGNOSED, AWAITING_APPROVAL, IN_PROGRESS, AWAITING_PARTS, COMPLETED, REJECTED,
    CANCELLED;

    Set<RepairStatus> next() {
        return switch (this) {
            case REPORTED -> Set.of(AWAITING_INSPECTION, DIAGNOSED, IN_PROGRESS, CANCELLED);
            case AWAITING_INSPECTION -> Set.of(DIAGNOSED, CANCELLED);
            case DIAGNOSED -> Set.of(AWAITING_APPROVAL, IN_PROGRESS, CANCELLED);
            case AWAITING_APPROVAL -> Set.of(IN_PROGRESS, REJECTED, CANCELLED);
            case IN_PROGRESS -> Set.of(AWAITING_PARTS, COMPLETED, CANCELLED);
            case AWAITING_PARTS -> Set.of(IN_PROGRESS, CANCELLED);
            case REJECTED -> Set.of(DIAGNOSED, CANCELLED);
            case COMPLETED, CANCELLED -> Set.of();
        };
    }

    boolean closed() { return this == COMPLETED || this == CANCELLED; }
}
