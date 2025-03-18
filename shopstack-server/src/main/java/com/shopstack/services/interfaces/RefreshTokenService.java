package com.shopstack.services.interfaces;

import com.shopstack.model.RefreshToken;
import com.shopstack.model.User;

/**
 * Interface for refresh token service.
 */
public interface RefreshTokenService {

    /**
     * Creates a new refresh token family for the user.
     *
     * @param user the user.
     * @return RefreshToken entity with its raw token populated transiently.
     */
    RefreshToken createRefreshToken(User user);

    /**
     * Validates a refresh token.
     *
     * @param token the raw refresh token string.
     * @return RefreshToken if valid.
     * @throws RuntimeException if token is invalid, expired or revoked.
     */
    RefreshToken verifyRefreshToken(String token);

    /**
     * Rotates a refresh token: marks the presented token as used and issues a new one
     * in the same family.
     *
     * @param token the raw refresh token string.
     * @return the new token, with its raw value populated.
     */
    RefreshToken rotateRefreshToken(String token);

    /**
     * Revokes all refresh tokens for a user.
     *
     * @param username the username.
     */
    void revokeUserTokens(String username);

    /**
     * Deletes a specific refresh token.
     *
     * @param token the raw refresh token string.
     */
    void deleteRefreshToken(String token);
}
