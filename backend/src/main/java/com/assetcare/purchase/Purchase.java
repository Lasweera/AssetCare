package com.assetcare.purchase;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
public class Purchase {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID assetId;
    /** The workspace that recorded it. It does not follow the asset to a new owner. */
    private UUID workspaceId;
    private LocalDate purchasedOn;
    @Column(precision = 14, scale = 2) private BigDecimal price;
    @JdbcTypeCode(SqlTypes.CHAR) @Column(length = 3) private String currency;
    private String vendor;
    private String location;
    private String invoiceNumber;
    private String paymentRef;
    private String notes;
    private UUID createdById;
    @CreationTimestamp private Instant createdAt;
    @UpdateTimestamp private Instant updatedAt;

    protected Purchase() {}

    Purchase(UUID assetId, UUID workspaceId, UUID createdById) {
        this.assetId = assetId;
        this.workspaceId = workspaceId;
        this.createdById = createdById;
    }

    void apply(PurchaseController.PurchaseRequest r) {
        purchasedOn = r.purchasedOn();
        price = r.price();
        currency = r.currency();
        vendor = r.vendor();
        location = r.location();
        invoiceNumber = r.invoiceNumber();
        paymentRef = r.paymentRef();
        notes = r.notes();
    }

    UUID getId() { return id; }
    UUID getWorkspaceId() { return workspaceId; }
    LocalDate getPurchasedOn() { return purchasedOn; }
    BigDecimal getPrice() { return price; }
    String getCurrency() { return currency; }
    String getVendor() { return vendor; }
    String getLocation() { return location; }
    String getInvoiceNumber() { return invoiceNumber; }
    String getPaymentRef() { return paymentRef; }
    String getNotes() { return notes; }
    Instant getCreatedAt() { return createdAt; }
    Instant getUpdatedAt() { return updatedAt; }
}
