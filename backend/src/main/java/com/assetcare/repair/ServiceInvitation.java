package com.assetcare.repair;

import com.assetcare.workspace.InvitationStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class ServiceInvitation {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID repairId;
    private String providerEmail;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private InvitationStatus status = InvitationStatus.PENDING;
    @JdbcTypeCode(SqlTypes.ARRAY) private List<String> sharedFields;
    private UUID invitedById;
    private UUID acceptedById;
    private Instant expiresAt;
    @CreationTimestamp private Instant createdAt;

    protected ServiceInvitation() {}

    ServiceInvitation(UUID repairId, String providerEmail, List<String> sharedFields, UUID invitedById,
            Instant expiresAt) {
        this.repairId = repairId;
        this.providerEmail = providerEmail;
        this.sharedFields = sharedFields;
        this.invitedById = invitedById;
        this.expiresAt = expiresAt;
    }

    void accept(UUID userId) {
        status = InvitationStatus.ACCEPTED;
        acceptedById = userId;
    }

    void reject() { status = InvitationStatus.REJECTED; }

    void cancel() { status = InvitationStatus.CANCELLED; }

    /** The expiry limits how long it can be accepted, not how long the job takes. */
    boolean live() {
        return status == InvitationStatus.ACCEPTED
                || status == InvitationStatus.PENDING && expiresAt.isAfter(Instant.now());
    }

    UUID getId() { return id; }
    UUID getRepairId() { return repairId; }
    String getProviderEmail() { return providerEmail; }
    InvitationStatus getStatus() { return status; }
    List<String> getSharedFields() { return sharedFields; }
    UUID getInvitedById() { return invitedById; }
    UUID getAcceptedById() { return acceptedById; }
    Instant getExpiresAt() { return expiresAt; }
}
