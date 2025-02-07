package com.shopstack.repositories;

import com.shopstack.model.RefreshToken;
import com.shopstack.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

/**
 * Repository for {@link RefreshToken}
 */
@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /**
     * Find a refresh token by its SHA-256 hash.
     *
     * @param tokenHash the hash.
     * @return Optional of RefreshToken.
     */
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Delete all refresh tokens for a user.
     *
     * @param user the user.
     */
    @Modifying
    @Query("DELETE FROM refresh_tokens rt WHERE rt.user = :user")
    void deleteByUser(User user);

    /**
     * Revoke all active tokens for a user.
     *
     * @param userId the user ID.
     */
    @Modifying
    @Query("UPDATE refresh_tokens rt SET rt.revoked = true WHERE rt.user.id = :userId AND rt.revoked = false")
    void revokeAllUserTokens(Long userId);

    /**
     * Revoke every token issued from the same login, including descendants.
     *
     * @param familyId token family.
     * @return number of revoked tokens.
     */
    @Modifying
    @Query("UPDATE refresh_tokens rt SET rt.revoked = true WHERE rt.familyId = :familyId AND rt.revoked = false")
    int revokeFamily(String familyId);

    /**
     * Atomically consumes a refresh token. Only the first concurrent rotation can
     * update the row; a result of zero means the token was already used and must be
     * treated as reuse.
     *
     * @param id token id.
     * @param usedAt rotation instant.
     * @param replacementHash hash of the replacement token.
     * @return number of rows updated (0 or 1).
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE refresh_tokens rt SET rt.usedAt = :usedAt, rt.revoked = true, "
            + "rt.replacedByHash = :replacementHash WHERE rt.id = :id AND rt.usedAt IS NULL")
    int markAsUsed(@Param("id") Long id,
                   @Param("usedAt") Instant usedAt,
                   @Param("replacementHash") String replacementHash);
}
