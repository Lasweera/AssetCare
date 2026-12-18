package com.assetcare.purchase;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PurchaseView(UUID id, LocalDate purchasedOn, BigDecimal price, String currency, String vendor,
        String location, String invoiceNumber, String paymentRef, String notes, Instant createdAt,
        Instant updatedAt, boolean fromPreviousOwner) {
    /** A previous owner's payment reference and notes stay private. */
    static PurchaseView of(Purchase p, UUID viewer) {
        var shared = !p.getWorkspaceId().equals(viewer);
        return new PurchaseView(p.getId(), p.getPurchasedOn(), p.getPrice(), p.getCurrency(), p.getVendor(),
                p.getLocation(), p.getInvoiceNumber(), shared ? null : p.getPaymentRef(),
                shared ? null : p.getNotes(), p.getCreatedAt(), p.getUpdatedAt(), shared);
    }
}
