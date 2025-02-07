package com.shopstack.services;

import com.shopstack.exceptions.UserDoesntExistException;
import com.shopstack.model.User;
import com.shopstack.repositories.UserRepository;
import com.shopstack.services.interfaces.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Revokes every credential belonging to an account.
 *
 * <p>Refresh tokens are revoked through the refresh-token service. Access tokens
 * are stateless, so their revocation is a token-version bump: the JWT filter only
 * accepts a token whose {@code tv} claim equals the user's current version.</p>
 */
@Service
@RequiredArgsConstructor
public class TokenRevocationService {

    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokenService;

    /**
     * Increments the user's token version and revokes their refresh tokens.
     *
     * @param user the account whose sessions must end.
     */
    @Transactional
    public void revokeAllSessions(User user) {
        User managed = userRepository.findById(user.getId())
                .orElseThrow(() -> new UserDoesntExistException("username_not_found"));
        managed.setTokenVersion(managed.getTokenVersion() + 1);
        userRepository.save(managed);
        refreshTokenService.revokeUserTokens(managed.getUsername());
    }

    /**
     * Revokes every session of a username.
     *
     * @param username account username.
     */
    @Transactional
    public void revokeAllSessions(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UserDoesntExistException("username_not_found"));
        revokeAllSessions(user);
    }
}
