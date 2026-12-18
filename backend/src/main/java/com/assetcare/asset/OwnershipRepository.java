package com.assetcare.asset;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface OwnershipRepository extends JpaRepository<OwnershipPeriod, UUID> {
    List<OwnershipPeriod> findByAssetIdOrderByStartedAt(UUID assetId);

    /** An asset that came back again is not a past one. */
    @Query("""
            select p from OwnershipPeriod p where p.workspaceId = :workspaceId and p.endedAt is not null
            and not exists (select 1 from OwnershipPeriod c where c.assetId = p.assetId
                and c.workspaceId = :workspaceId and c.endedAt is null)
            order by p.endedAt desc""")
    List<OwnershipPeriod> findFormer(UUID workspaceId);
}
