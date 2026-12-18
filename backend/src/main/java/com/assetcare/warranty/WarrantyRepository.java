package com.assetcare.warranty;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface WarrantyRepository extends JpaRepository<Warranty, UUID> {
    List<Warranty> findByAssetIdAndWorkspaceIdInOrderByEndsOn(UUID assetId, Collection<UUID> workspaceIds);

    Optional<Warranty> findByIdAndAssetIdAndWorkspaceId(UUID id, UUID assetId, UUID workspaceId);

    /** Warranties on assets this workspace owns now, whether recorded by it or shared with it. */
    @Query("""
            select w from Warranty w, Asset a
            where a.id = w.assetId and a.workspaceId = :workspaceId and a.archivedAt is null
              and w.endsOn between :from and :to
              and (w.workspaceId = :workspaceId or exists (
                  select g.id from RecordGrant g where g.assetId = a.id and g.recipientWorkspaceId = :workspaceId
                    and g.sourceWorkspaceId = w.workspaceId and g.category = :category))
            order by w.endsOn""")
    List<Warranty> findExpiring(UUID workspaceId, LocalDate from, LocalDate to,
            com.assetcare.asset.RecordCategory category);
}
