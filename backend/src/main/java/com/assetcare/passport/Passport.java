package com.assetcare.passport;

import com.assetcare.component.ComponentRecords.ComponentView;
import com.assetcare.document.DocumentView;
import com.assetcare.inspection.InspectionRecords.InspectionView;
import com.assetcare.maintenance.MaintenanceRecords.ReadingView;
import com.assetcare.maintenance.MaintenanceRecords.RecordView;
import com.assetcare.purchase.PurchaseView;
import com.assetcare.repair.RepairRecords.RepairView;
import com.assetcare.warranty.WarrantyView;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The private passport, and the documented JSON export format "assetcare.passport" version 2. */
record Passport(String format, int formatVersion, Instant generatedAt, Identity asset, List<Ownership> ownership,
        List<WarrantyView> warranties, List<PurchaseView> purchases, List<RecordView> maintenance, List<ReadingView> usageReadings,
        List<RepairView> repairs, List<InspectionView> inspections, List<ComponentView> components,
        List<DocumentView> documents,
        List<Event> timeline) {
    record Identity(UUID id, String publicCode, String name, String description, String category, String brand,
            String manufacturer, String model, String serialNumber, String sku, String status, String condition,
            Map<String, String> customFields) {}

    /** Earlier owners appear only as periods, never by name. */
    record Ownership(Instant from, Instant to, boolean yours) {}

    record Event(Instant occurredAt, String type, String summary, String verification, String source) {}
}
