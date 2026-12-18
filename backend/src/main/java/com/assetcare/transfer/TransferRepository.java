package com.assetcare.transfer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface TransferRepository extends JpaRepository<OwnershipTransfer, UUID> {
    List<OwnershipTransfer> findByAssetIdAndFromWorkspaceIdOrderByCreatedAtDesc(UUID assetId, UUID workspaceId);

    Optional<OwnershipTransfer> findByIdAndAssetIdAndFromWorkspaceId(UUID id, UUID assetId, UUID workspaceId);

    @Query("""
            select t from OwnershipTransfer t
            where t.recipientEmail = :email and t.status = :pending and t.expiresAt > instant
            order by t.createdAt desc""")
    List<OwnershipTransfer> findIncoming(String email, TransferStatus pending);

    @Modifying
    @Query("""
            update OwnershipTransfer t set t.status = :expired
            where t.assetId = :assetId and t.status = :pending and t.expiresAt <= instant""")
    void expire(UUID assetId, TransferStatus pending, TransferStatus expired);

    /** Zero means it was already answered, cancelled or has expired. */
    @Modifying
    @Query("""
            update OwnershipTransfer t set t.status = :status, t.respondedAt = instant
            where t.id = :id and t.status = :pending and t.expiresAt > instant""")
    int close(UUID id, TransferStatus status, TransferStatus pending);
}
