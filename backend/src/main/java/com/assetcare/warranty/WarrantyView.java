package com.assetcare.warranty;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

public record WarrantyView(UUID id, UUID assetId, String name, String provider, WarrantyType type, LocalDate startsOn,
        LocalDate endsOn, String state, String coverage, String exclusions, String claimContact, UUID documentId,
        UUID componentId, boolean fromPreviousOwner) {
    /** A previous owner's document is not shared along with their warranty. */
    static WarrantyView of(Warranty w, UUID viewer) {
        var shared = !w.getWorkspaceId().equals(viewer);
        return new WarrantyView(w.getId(), w.getAssetId(), w.getName(), w.getProvider(), w.getType(), w.getStartsOn(),
                w.getEndsOn(), state(w.getStartsOn(), w.getEndsOn()), w.getCoverage(), w.getExclusions(),
                w.getClaimContact(), shared ? null : w.getDocumentId(), w.getComponentId(), shared);
    }

    private static String state(LocalDate startsOn, LocalDate endsOn) {
        var today = LocalDate.now(ZoneOffset.UTC);
        if (startsOn != null && startsOn.isAfter(today)) return "UPCOMING";
        if (endsOn == null) return "UNKNOWN_END";
        return endsOn.isBefore(today) ? "EXPIRED" : "ACTIVE";
    }
}
