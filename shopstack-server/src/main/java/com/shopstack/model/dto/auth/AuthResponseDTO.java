package com.shopstack.model.dto.auth;

import lombok.Data;

import static com.shopstack.security.SecurityConstants.JWT_HEADER;

/**
 * Authorization response DTO.
 */
@Data
public class AuthResponseDTO {

    /**
     * Access token.
     */
    private String accessToken;

    /**
     * Refresh token.
     */
    private String refreshToken;

    /**
     * Token's type.
     */
    private String tokenType = JWT_HEADER;

    /**
     * Constructor.
     *
     * @param accessToken is the access token.
     */
    public AuthResponseDTO(final String accessToken) {
        this.accessToken = accessToken;
    }

    /**
     * Constructor with access and refresh tokens.
     *
     * @param accessToken is the access token.
     * @param refreshToken is the refresh token.
     */
    public AuthResponseDTO(final String accessToken, final String refreshToken) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
    }
}
