package com.shopstack.security;

/**
 * Constant values for security configuration.
 */
public class SecurityConstants {

    /**
     * Time after which JWT token expires (15 minutes).
     */
    public static final long JWT_EXPIRATION = 900000;

    /**
     * Time after which refresh token expires (7 days).
     */
    public static final long REFRESH_TOKEN_EXPIRATION = 604800000;

    /**
     * Bearer part from the auth header.
     */
    public static final String JWT_HEADER = "Bearer ";

    /**
     * Auth header.
     */
    public static final String AUTH_HEADER = "Authorization";

    /**
     * Private constructor to not allow instantiation.
     */
    private SecurityConstants() {

    }
}
