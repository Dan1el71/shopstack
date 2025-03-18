package com.shopstack.services.interfaces;

import com.shopstack.model.dto.auth.AuthResponseDTO;
import com.shopstack.model.dto.auth.LoginDTO;
import com.shopstack.model.dto.auth.RegisterDTO;

/**
 * Interface for authentication/authorization service.
 */
public interface AuthService {

    /**
     * Registers the user. Public registration only creates USER or SELLER accounts.
     *
     * @param registerDTO is the register DTO.
     */
    void register(final RegisterDTO registerDTO);

    /**
     * Logins the user.
     *
     * @param loginDTO is the login DTO.
     * @return AuthResponseDTO with access and refresh tokens.
     */
    AuthResponseDTO login(final LoginDTO loginDTO);

    /**
     * Refreshes the access token and rotates the refresh token.
     *
     * @param refreshToken the current refresh token.
     * @return new access and refresh tokens.
     */
    AuthResponseDTO refreshAccessToken(final String refreshToken);

    /**
     * Logs out the user by revoking their refresh tokens.
     *
     * @param username the username.
     */
    void logout(final String username);
}
