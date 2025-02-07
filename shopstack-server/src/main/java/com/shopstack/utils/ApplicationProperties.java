package com.shopstack.utils;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Class that stores properties.
 */
@Component
public class ApplicationProperties {
    /**
     * JWT Secret.
     */
    @Value("${jwt.secret}")
    public String jwtSecret;

    /**
     * Expected token issuer ({@code iss}). Tokens signed for another issuer are
     * rejected even when the signing key is the same.
     */
    @Value("${jwt.issuer:shopstack-server}")
    public String jwtIssuer;

    /**
     * Expected token audience ({@code aud}). It pins the access token to this API.
     */
    @Value("${jwt.audience:shopstack-api}")
    public String jwtAudience;
}
