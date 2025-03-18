package com.shopstack.security;

import com.shopstack.utils.ApplicationProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.security.core.Authentication;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import static com.shopstack.security.SecurityConstants.JWT_EXPIRATION;
import static io.jsonwebtoken.SignatureAlgorithm.HS512;

/**
 * Class that generates JWT tokens.
 */
@Component
@SuppressWarnings("java:S6437")
public class JwtProvider {

    private static final Logger LOGGER = LoggerFactory.getLogger(JwtProvider.class);

    /**
     * Application properties.
     */
    private final ApplicationProperties applicationProperties;

    /**
     * Issuer written to and required from every access token.
     */
    private final String issuer;

    /**
     * Audience written to and required from every access token.
     */
    private final String audience;

    /**
     * Constructor.
     *
     * @param applicationProperties is the application's properties.
     */
    public JwtProvider(ApplicationProperties applicationProperties) {
        this.applicationProperties = applicationProperties;
        this.issuer = applicationProperties.jwtIssuer == null || applicationProperties.jwtIssuer.isBlank()
                ? "shopstack-server" : applicationProperties.jwtIssuer;
        this.audience = applicationProperties.jwtAudience == null || applicationProperties.jwtAudience.isBlank()
                ? "shopstack-api" : applicationProperties.jwtAudience;
    }

    /**
     * Generates a token bound to the account's current token version.
     *
     * <p>The {@code jti} makes every token individually identifiable in logs. The
     * {@code tv} claim is the revocation mechanism: the authentication filter
     * compares it with the version stored on the user, so incrementing that
     * version invalidates every token issued before the change.</p>
     *
     * @param authentication is the authentication object.
     * @param tokenVersion   current version of the user's token generation.
     * @return JWT Token.
     */
    public String generateToken(Authentication authentication, long tokenVersion) {
        String username = authentication.getName();
        Date currentDate = new Date();
        Date expiringDate = new Date(currentDate.getTime() + JWT_EXPIRATION);

        return Jwts.builder()
                .setId(UUID.randomUUID().toString())
                .setSubject(username)
                .setIssuer(issuer)
                .setAudience(audience)
                .setIssuedAt(currentDate)
                .setExpiration(expiringDate)
                .claim("tv", tokenVersion)
                .signWith(getSigningKey(), HS512)
                .compact();
    }

    /**
     * Returns the username from a JWT Token.
     *
     * @param token is the JWT token.
     * @return the username.
     */
    public String getUsernameFromJWT(final String token) {
        return parseClaims(token).getSubject();
    }

    /**
     * Returns the token generation carried by an access token.
     *
     * @param token is the JWT token.
     * @return the token version, or -1 when the claim is absent or malformed.
     */
    public long getTokenVersion(final String token) {
        Object version = parseClaims(token).get("tv");
        return version instanceof Number number ? number.longValue() : -1;
    }

    /**
     * Validates a JWT Token.
     *
     * <p>An invalid, tampered or expired token is an expected authentication
     * failure, not a server error, so this method never throws.</p>
     *
     * @param token is the JWT token.
     * @return <code>true</code> if JWT token is valid and <code>false</code> otherwise.
     */
    public boolean validateToken(final String token) {
        try {
            parseClaims(token);
            return true;
        } catch (Exception e) {
            LOGGER.debug("Rejected invalid JWT: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Parses a token and enforces signature, expiry, issuer and audience. Every
     * read goes through this method, so a token minted by another service with a
     * shared key cannot be replayed against this API.
     *
     * @param token signed compact JWT.
     * @return verified claims.
     */
    private Claims parseClaims(final String token) {
        return Jwts.parserBuilder()
                .setSigningKey(getSigningKey())
                .requireIssuer(issuer)
                .requireAudience(audience)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    /**
     * Generates a secure random refresh token.
     *
     * @return A secure random refresh token string.
     */
    public String generateRefreshToken() {
        byte[] randomBytes = new byte[64];
        new SecureRandom().nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    /**
     * Gets signing key from JWT secret.
     *
     * @return <code>Key</code>.
     */
    private Key getSigningKey() {
        byte[] keyBytes = Decoders.BASE64.decode(applicationProperties.jwtSecret);
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
