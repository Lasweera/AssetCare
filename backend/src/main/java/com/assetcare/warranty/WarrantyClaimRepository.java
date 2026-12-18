package com.assetcare.warranty;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface WarrantyClaimRepository extends JpaRepository<WarrantyClaim, UUID> {
    List<WarrantyClaim> findByWarrantyIdOrderBySubmittedOn(UUID warrantyId);

    Optional<WarrantyClaim> findByIdAndWarrantyId(UUID id, UUID warrantyId);
}
