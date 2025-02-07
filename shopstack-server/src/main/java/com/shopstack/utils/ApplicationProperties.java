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
}
