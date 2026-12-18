package com.assetcare.qr;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface QrCodeRepository extends JpaRepository<QrCode, UUID> {
    List<QrCode> findByAssetIdOrderByCreatedAt(UUID assetId);

    Optional<QrCode> findByIdAndAssetId(UUID id, UUID assetId);

    Optional<QrCode> findByToken(String token);
}
