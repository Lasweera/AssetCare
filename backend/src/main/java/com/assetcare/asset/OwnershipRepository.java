package com.assetcare.asset;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface OwnershipRepository extends JpaRepository<OwnershipPeriod, UUID> {
    List<OwnershipPeriod> findByAssetIdOrderByStartedAt(UUID assetId);
}
