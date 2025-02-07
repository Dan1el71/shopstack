package com.shopstack.services;

import com.shopstack.exceptions.RefreshTokenExpiredException;
import com.shopstack.exceptions.RefreshTokenRevokedException;
import com.shopstack.exceptions.UserDoesntExistException;
import com.shopstack.model.RefreshToken;
import com.shopstack.model.User;
import com.shopstack.repositories.RefreshTokenRepository;
import com.shopstack.repositories.UserRepository;
import com.shopstack.security.JwtProvider;
import com.shopstack.security.TokenHasher;
import com.shopstack.services.interfaces.RefreshTokenService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

import static com.shopstack.security.SecurityConstants.REFRESH_TOKEN_EXPIRATION;

/**
 * Implementation for {@link RefreshTokenService}
 */
@Service
@AllArgsConstructor
@Slf4j
public class RefreshTokenServiceImpl implements RefreshTokenService {

    /**
     * Refresh token repository.
     */
    private final RefreshTokenRepository refreshTokenRepository;

    /**
     * User repository.
     */
    private final UserRepository userRepository;

    /**
     * JWT Provider.
     */
    private final JwtProvider jwtProvider;

    /**
     * Creates a new refresh token for the user.
     *
     * @param user the user.
     * @return RefreshToken entity.
     */
    @Override
    @Transactional
    public RefreshToken createRefreshToken(User user) {
        String rawToken = jwtProvider.generateRefreshToken();
        return saveNewToken(user, rawToken, UUID.randomUUID().toString(), null);
    }

    /**
     * Validates a refresh token.
     *
     * @param token the raw refresh token string.
     * @return RefreshToken if valid.
     * @throws RuntimeException if token is invalid, expired or revoked.
     */
    @Override
    @Transactional(noRollbackFor = {RefreshTokenRevokedException.class, RefreshTokenExpiredException.class})
    public RefreshToken verifyRefreshToken(String token) {
        RefreshToken refreshToken = refreshTokenRepository.findByTokenHash(TokenHasher.sha256(token))
                .orElseThrow(() -> new RuntimeException("refresh_token_not_found"));

        if (refreshToken.getUsedAt() != null) {
            reuseDetected(refreshToken);
        }

        if (refreshToken.isRevoked()) {
            throw new RefreshTokenRevokedException("refresh_token_revoked");
        }

        if (refreshToken.getExpiryDate().isBefore(Instant.now())) {
            refreshTokenRepository.delete(refreshToken);
            throw new RefreshTokenExpiredException("refresh_token_expired");
        }

        return refreshToken;
    }

    /**
     * Rotates a refresh token and revokes the whole family on reuse.
     *
     * @param token raw token.
     * @return the replacement token.
     */
    @Override
    @Transactional(noRollbackFor = {RefreshTokenRevokedException.class, RefreshTokenExpiredException.class})
    public RefreshToken rotateRefreshToken(String token) {
        RefreshToken current = verifyRefreshToken(token);

        String rawReplacement = jwtProvider.generateRefreshToken();
        String replacementHash = TokenHasher.sha256(rawReplacement);

        // Consume the token with a conditional UPDATE. Two concurrent rotations can
        // both read a fresh row, but only one gets here with used_at still NULL.
        Instant usedAt = Instant.now();
        int consumed = refreshTokenRepository.markAsUsed(current.getId(), usedAt, replacementHash);
        if (consumed == 0) {
            reuseDetected(current);
        }

        current.setUsedAt(usedAt);
        current.setRevoked(true);
        current.setReplacedByHash(replacementHash);

        return saveNewToken(current.getUser(), rawReplacement, current.getFamilyId(), current);
    }

    /**
     * Revokes all tokens of the family when a consumed token is presented again.
     */
    private void reuseDetected(RefreshToken token) {
        int revoked = refreshTokenRepository.revokeFamily(token.getFamilyId());
        log.warn("Refresh token reuse detected for family {}; {} token(s) revoked", token.getFamilyId(), revoked);
        throw new RefreshTokenRevokedException("refresh_token_reuse_detected");
    }

    private RefreshToken saveNewToken(User user, String rawToken, String familyId, RefreshToken replaced) {
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUser(user);
        refreshToken.setTokenHash(TokenHasher.sha256(rawToken));
        refreshToken.setRawToken(rawToken);
        refreshToken.setFamilyId(familyId);
        refreshToken.setExpiryDate(Instant.now().plusMillis(REFRESH_TOKEN_EXPIRATION));
        refreshToken.setCreatedAt(Instant.now());
        refreshToken.setRevoked(false);
        if (replaced != null) {
            replaced.setReplacedByHash(refreshToken.getTokenHash());
        }

        return refreshTokenRepository.save(refreshToken);
    }

    /**
     * Revokes all refresh tokens for a user.
     *
     * @param username the username.
     */
    @Override
    @Transactional
    public void revokeUserTokens(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UserDoesntExistException("username_not_found"));

        refreshTokenRepository.revokeAllUserTokens(user.getId());
    }

    /**
     * Deletes a specific refresh token.
     *
     * @param token the refresh token string.
     */
    @Override
    @Transactional
    public void deleteRefreshToken(String token) {
        refreshTokenRepository.findByTokenHash(TokenHasher.sha256(token)).ifPresent(refreshTokenRepository::delete);
    }
}
