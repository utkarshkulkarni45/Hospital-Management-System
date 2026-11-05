package com.utkarsh.hms.auth.repository;

import com.utkarsh.hms.auth.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    void deleteByUserId(Long userId);

    /**
     * Revokes every live session of one user. This runs in its own transaction
     * because the request that detects the token replay answers 401, and that
     * rollback must not undo the revocation it just performed.
     */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query("update RefreshToken t set t.revoked = true "
            + "where t.user.id = :userId and t.revoked = false and t.expiresAt > :now")
    int revokeLiveSessions(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
