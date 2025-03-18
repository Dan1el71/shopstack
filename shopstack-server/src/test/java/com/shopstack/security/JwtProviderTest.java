package com.shopstack.security;

import com.shopstack.utils.ApplicationProperties;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.security.Key;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import static io.jsonwebtoken.SignatureAlgorithm.HS512;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for JWT validation. Invalid tokens are authentication failures and
 * must be reported with {@code false}, never with an exception.
 */
class JwtProviderTest {

    private static final byte[] SECRET_BYTES = new byte[96];
    private static final String ISSUER = "shopstack-server";
    private static final String AUDIENCE = "shopstack-api";

    private JwtProvider jwtProvider;
    private ApplicationProperties properties;

    @BeforeEach
    void setUp() {
        properties = new ApplicationProperties();
        properties.jwtSecret = Base64.getEncoder().encodeToString(SECRET_BYTES);
        properties.jwtIssuer = ISSUER;
        properties.jwtAudience = AUDIENCE;
        jwtProvider = new JwtProvider(properties);
    }

    @Test
    void validTokenIsAcceptedAndCarriesIssuerAudienceAndVersion() {
        String token = jwtProvider.generateToken(
                new UsernamePasswordAuthenticationToken("buyer", null, List.of()), 3L);

        assertTrue(jwtProvider.validateToken(token));
        assertEquals("buyer", jwtProvider.getUsernameFromJWT(token));
        assertEquals(3L, jwtProvider.getTokenVersion(token));

        io.jsonwebtoken.Claims claims = Jwts.parserBuilder()
                .setSigningKey(Keys.hmacShaKeyFor(SECRET_BYTES))
                .build()
                .parseClaimsJws(token)
                .getBody();
        assertEquals(ISSUER, claims.getIssuer());
        assertEquals(AUDIENCE, claims.getAudience());
    }

    @Test
    void tokenWithoutVersionClaimReportsMinusOne() {
        Key signingKey = Keys.hmacShaKeyFor(SECRET_BYTES);
        String legacy = Jwts.builder()
                .setSubject("buyer")
                .setIssuer(ISSUER)
                .setAudience(AUDIENCE)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(signingKey, HS512)
                .compact();

        assertEquals(-1L, jwtProvider.getTokenVersion(legacy));
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() {
        Key signingKey = Keys.hmacShaKeyFor(SECRET_BYTES);
        String foreignIssuer = Jwts.builder()
                .setSubject("buyer")
                .setIssuer("another-service")
                .setAudience(AUDIENCE)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(signingKey, HS512)
                .compact();

        assertFalse(jwtProvider.validateToken(foreignIssuer));
    }

    @Test
    void tokenForAnotherAudienceIsRejected() {
        Key signingKey = Keys.hmacShaKeyFor(SECRET_BYTES);
        String foreignAudience = Jwts.builder()
                .setSubject("buyer")
                .setIssuer(ISSUER)
                .setAudience("another-api")
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(signingKey, HS512)
                .compact();

        assertFalse(jwtProvider.validateToken(foreignAudience));
    }

    @Test
    void tokenWithoutIssuerOrAudienceIsRejected() {
        Key signingKey = Keys.hmacShaKeyFor(SECRET_BYTES);
        String unbound = Jwts.builder()
                .setSubject("buyer")
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(signingKey, HS512)
                .compact();

        assertFalse(jwtProvider.validateToken(unbound));
    }

    @Test
    void malformedTokenIsRejectedWithoutThrowing() {
        assertFalse(jwtProvider.validateToken("not-a-real-jwt"));
        assertFalse(jwtProvider.validateToken(""));
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        byte[] otherKeyBytes = new byte[96];
        Arrays.fill(otherKeyBytes, (byte) 1);
        Key otherKey = Keys.hmacShaKeyFor(otherKeyBytes);
        String forged = Jwts.builder()
                .setSubject("attacker")
                .setIssuer(ISSUER)
                .setAudience(AUDIENCE)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(otherKey, HS512)
                .compact();

        assertFalse(jwtProvider.validateToken(forged));
    }

    @Test
    void expiredTokenIsRejectedWithoutThrowing() {
        Key signingKey = Keys.hmacShaKeyFor(SECRET_BYTES);
        String expired = Jwts.builder()
                .setSubject("buyer")
                .setIssuer(ISSUER)
                .setAudience(AUDIENCE)
                .setIssuedAt(new Date(System.currentTimeMillis() - 120_000))
                .setExpiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(signingKey, HS512)
                .compact();

        assertFalse(jwtProvider.validateToken(expired));
    }
}
