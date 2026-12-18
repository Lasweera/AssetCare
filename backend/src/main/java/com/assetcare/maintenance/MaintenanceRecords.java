package com.assetcare.maintenance;

import com.assetcare.asset.RecordCategory;
import com.assetcare.asset.RecordVisibility;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class MaintenanceRecords {
    public record RecordView(UUID id, UUID planId, String title, String description, MaintenanceStatus status,
            LocalDate scheduledOn, Instant completedAt, UUID assigneeId, String providerName, BigDecimal cost,
            String currency, String partsUsed, String notes, boolean fromPreviousOwner, Integer version) {}

    public record ReadingView(UUID id, String unit, BigDecimal value, Instant readAt) {}

    private final RecordRepository records;
    private final ReadingRepository readings;
    private final RecordVisibility visibility;

    MaintenanceRecords(RecordRepository records, ReadingRepository readings, RecordVisibility visibility) {
        this.records = records;
        this.readings = readings;
        this.visibility = visibility;
    }

    /** In the order the work happened or is due. The caller must already have checked access to the asset. */
    public List<RecordView> visible(UUID assetId, UUID workspaceId) {
        return records.findByAssetIdAndWorkspaceIdInOrderByCreatedAt(assetId, sources(assetId, workspaceId)).stream()
                .map(r -> view(r, workspaceId))
                .sorted(Comparator.comparing(MaintenanceRecords::when, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    public List<ReadingView> readings(UUID assetId, UUID workspaceId) {
        return readings.findByAssetIdAndWorkspaceIdInOrderByReadAt(assetId, sources(assetId, workspaceId)).stream()
                .map(r -> new ReadingView(r.getId(), r.getUnit(), r.getValue(), r.getReadAt()))
                .toList();
    }

    BigDecimal highest(UUID assetId, UUID workspaceId, String unit) {
        return readings.findFirstByAssetIdAndWorkspaceIdInAndUnitOrderByValueDesc(
                        assetId, sources(assetId, workspaceId), unit)
                .map(UsageReading::getValue)
                .orElse(null);
    }

    /** A previous owner's costs, notes and staff stay private. */
    static RecordView view(MaintenanceRecord r, UUID viewer) {
        var shared = !r.getWorkspaceId().equals(viewer);
        return new RecordView(r.getId(), r.getPlanId(), r.getTitle(), r.getDescription(), r.getStatus(),
                r.getScheduledOn(), r.getCompletedAt(), shared ? null : r.getAssigneeId(), r.getProviderName(),
                shared ? null : r.getCost(), shared ? null : r.getCurrency(), r.getPartsUsed(),
                shared ? null : r.getNotes(), shared, r.getVersion());
    }

    private static LocalDate when(RecordView r) {
        return r.completedAt() != null ? LocalDate.ofInstant(r.completedAt(), ZoneOffset.UTC) : r.scheduledOn();
    }

    private java.util.Set<UUID> sources(UUID assetId, UUID workspaceId) {
        return visibility.sources(assetId, workspaceId, RecordCategory.MAINTENANCE);
    }
}
