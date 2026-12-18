package com.assetcare.auth;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AuthTokenRepository extends JpaRepository<AuthToken, UUID> {
    Optional<AuthToken> findByTokenHash(String tokenHash);

    /** Single use: only one caller can move a token from unused to used. */
    @Modifying
    @Query("""
            update AuthToken t set t.usedAt = instant
            where t.tokenHash = :hash and t.purpose = :purpose and t.usedAt is null and t.expiresAt > instant""")
    int consume(String hash, TokenPurpose purpose);

    @Modifying
    @Query("update AuthToken t set t.usedAt = instant where t.userId = :userId and t.purpose = :purpose and t.usedAt is null")
    void retire(UUID userId, TokenPurpose purpose);
}
