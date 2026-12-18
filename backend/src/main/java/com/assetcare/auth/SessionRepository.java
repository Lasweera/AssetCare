package com.assetcare.auth;

import com.assetcare.security.AuthUser;
import com.assetcare.user.UserStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface SessionRepository extends JpaRepository<Session, UUID> {
    @Query("""
            select new com.assetcare.security.AuthUser(u.id, u.email, s.id)
            from Session s, User u
            where s.id = :sessionId and s.userId = :userId and u.id = s.userId
              and s.revokedAt is null and s.expiresAt > instant and u.status = :status""")
    Optional<AuthUser> findActiveUser(UUID sessionId, UUID userId, UserStatus status);

    @Query("""
            select s from Session s, User u
            where s.refreshTokenHash = :hash and u.id = s.userId
              and s.revokedAt is null and s.expiresAt > instant and u.status = :status""")
    Optional<Session> findUsable(String hash, UserStatus status);

    Optional<Session> findByPreviousTokenHashAndRevokedAtIsNull(String hash);

    @Query("select s from Session s where s.userId = :userId and s.revokedAt is null and s.expiresAt > instant order by s.lastUsedAt desc")
    List<Session> findOpen(UUID userId);

    /** Conditional on the old hash, so two concurrent refreshes cannot both win. */
    @Modifying @Transactional
    @Query("""
            update Session s set s.refreshTokenHash = :next, s.previousTokenHash = :current, s.lastUsedAt = instant
            where s.id = :id and s.refreshTokenHash = :current and s.revokedAt is null""")
    int rotate(UUID id, String current, String next);

    @Modifying @Transactional
    @Query("update Session s set s.revokedAt = instant where s.id = :id and s.userId = :userId and s.revokedAt is null")
    int revoke(UUID id, UUID userId);

    @Modifying @Transactional
    @Query("update Session s set s.revokedAt = instant where s.userId = :userId and s.revokedAt is null")
    void revokeAll(UUID userId);

    @Modifying @Transactional
    @Query("update Session s set s.revokedAt = instant where s.userId = :userId and s.id <> :keep and s.revokedAt is null")
    void revokeAllExcept(UUID userId, UUID keep);
}
