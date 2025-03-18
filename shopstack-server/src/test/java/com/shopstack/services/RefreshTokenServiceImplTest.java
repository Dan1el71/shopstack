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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceImplTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtProvider jwtProvider;

    @InjectMocks
    private RefreshTokenServiceImpl refreshTokenService;

    private User testUser;
    private RefreshToken testToken;
    private String rawToken;

    @BeforeEach
    void setUp() {
        testUser = new User();
        testUser.setId(1L);
        testUser.setUsername("testuser");
        testUser.setEmail("test@example.com");

        rawToken = "valid-refresh-token";
        testToken = new RefreshToken();
        testToken.setId(1L);
        testToken.setTokenHash(TokenHasher.sha256(rawToken));
        testToken.setRawToken(rawToken);
        testToken.setFamilyId("family-1");
        testToken.setUser(testUser);
        testToken.setExpiryDate(Instant.now().plusMillis(86400000));
        testToken.setCreatedAt(Instant.now());
        testToken.setRevoked(false);
    }

    @Test
    void createRefreshTokenStoresOnlyTheHash() {
        String generatedToken = "new-refresh-token";
        when(jwtProvider.generateRefreshToken()).thenReturn(generatedToken);
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> {
            RefreshToken token = invocation.getArgument(0);
            token.setId(2L);
            return token;
        });

        RefreshToken result = refreshTokenService.createRefreshToken(testUser);

        assertNotNull(result);
        assertEquals(testUser, result.getUser());
        assertEquals(generatedToken, result.getRawToken());
        assertEquals(TokenHasher.sha256(generatedToken), result.getTokenHash());
        assertNotEquals(generatedToken, result.getTokenHash());
        assertFalse(result.isRevoked());
        assertNotNull(result.getFamilyId());
        assertNotNull(result.getExpiryDate());
        assertNotNull(result.getCreatedAt());
        assertTrue(result.getExpiryDate().isAfter(Instant.now()));

        ArgumentCaptor<RefreshToken> tokenCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(tokenCaptor.capture());

        RefreshToken savedToken = tokenCaptor.getValue();
        assertEquals(TokenHasher.sha256(generatedToken), savedToken.getTokenHash());
        assertFalse(savedToken.isRevoked());
    }

    @Test
    void verifyRefreshTokenLooksUpTheHash() {
        when(refreshTokenRepository.findByTokenHash(TokenHasher.sha256(rawToken)))
                .thenReturn(Optional.of(testToken));

        RefreshToken result = refreshTokenService.verifyRefreshToken(rawToken);

        assertNotNull(result);
        assertEquals(testUser, result.getUser());
        assertFalse(result.isRevoked());
        verify(refreshTokenRepository, times(1)).findByTokenHash(TokenHasher.sha256(rawToken));
    }

    @Test
    void unknownTokenIsRejected() {
        when(refreshTokenRepository.findByTokenHash(TokenHasher.sha256("invalid-token")))
                .thenReturn(Optional.empty());

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenService.verifyRefreshToken("invalid-token"));

        assertEquals("refresh_token_not_found", exception.getMessage());
    }

    @Test
    void revokedTokenIsRejected() {
        testToken.setRevoked(true);
        when(refreshTokenRepository.findByTokenHash(TokenHasher.sha256(rawToken)))
                .thenReturn(Optional.of(testToken));

        RefreshTokenRevokedException exception = assertThrows(RefreshTokenRevokedException.class,
                () -> refreshTokenService.verifyRefreshToken(rawToken));

        assertEquals("refresh_token_revoked", exception.getMessage());
    }

    @Test
    void consumedTokenReuseRevokesTheWholeFamily() {
        testToken.setUsedAt(Instant.now().minusSeconds(1));
        testToken.setRevoked(true);
        when(refreshTokenRepository.findByTokenHash(TokenHasher.sha256(rawToken)))
                .thenReturn(Optional.of(testToken));
        when(refreshTokenRepository.revokeFamily("family-1")).thenReturn(2);

        RefreshTokenRevokedException exception = assertThrows(RefreshTokenRevokedException.class,
                () -> refreshTokenService.verifyRefreshToken(rawToken));

        assertEquals("refresh_token_reuse_detected", exception.getMessage());
        verify(refreshTokenRepository).revokeFamily("family-1");
    }

    @Test
    void expiredTokenIsDeleted() {
        testToken.setExpiryDate(Instant.now().minusMillis(1000));
        when(refreshTokenRepository.findByTokenHash(TokenHasher.sha256(rawToken)))
                .thenReturn(Optional.of(testToken));

        RefreshTokenExpiredException exception = assertThrows(RefreshTokenExpiredException.class,
                () -> refreshTokenService.verifyRefreshToken(rawToken));

        assertEquals("refresh_token_expired", exception.getMessage());
        verify(refreshTokenRepository).delete(testToken);
    }

    @Test
    void rotateIssuesANewTokenInTheSameFamily() {
        String replacement = "replacement-token";
        when(refreshTokenRepository.findByTokenHash(TokenHasher.sha256(rawToken)))
                .thenReturn(Optional.of(testToken));
        when(jwtProvider.generateRefreshToken()).thenReturn(replacement);
        when(refreshTokenRepository.markAsUsed(eq(1L), any(Instant.class), anyString())).thenReturn(1);
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RefreshToken rotated = refreshTokenService.rotateRefreshToken(rawToken);

        assertEquals(replacement, rotated.getRawToken());
        assertEquals(TokenHasher.sha256(replacement), rotated.getTokenHash());
        assertEquals("family-1", rotated.getFamilyId());
        assertFalse(rotated.isRevoked());
        assertNotEquals(testToken.getTokenHash(), rotated.getTokenHash());

        assertTrue(testToken.isRevoked());
        assertNotNull(testToken.getUsedAt());
        assertEquals(TokenHasher.sha256(replacement), testToken.getReplacedByHash());
        verify(refreshTokenRepository).markAsUsed(eq(1L), any(Instant.class), anyString());
        verify(refreshTokenRepository, times(1)).save(any(RefreshToken.class));
    }

    @Test
    void losingAConcurrentRotationIsTreatedAsReuse() {
        String replacement = "replacement-token";
        when(refreshTokenRepository.findByTokenHash(TokenHasher.sha256(rawToken)))
                .thenReturn(Optional.of(testToken));
        when(jwtProvider.generateRefreshToken()).thenReturn(replacement);
        // Another request consumed the row after this one read it.
        when(refreshTokenRepository.markAsUsed(eq(1L), any(Instant.class), anyString())).thenReturn(0);
        when(refreshTokenRepository.revokeFamily("family-1")).thenReturn(2);

        RefreshTokenRevokedException exception = assertThrows(RefreshTokenRevokedException.class,
                () -> refreshTokenService.rotateRefreshToken(rawToken));

        assertEquals("refresh_token_reuse_detected", exception.getMessage());
        verify(refreshTokenRepository).revokeFamily("family-1");
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
    }

    @Test
    void revokeUserTokensRevokesAllActiveTokens() {
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));

        refreshTokenService.revokeUserTokens("testuser");

        verify(refreshTokenRepository).revokeAllUserTokens(1L);
    }

    @Test
    void revokeUnknownUserThrows() {
        when(userRepository.findByUsername("nonexistent")).thenReturn(Optional.empty());

        UserDoesntExistException exception = assertThrows(UserDoesntExistException.class,
                () -> refreshTokenService.revokeUserTokens("nonexistent"));

        assertEquals("username_not_found", exception.getMessage());
        verify(refreshTokenRepository, never()).revokeAllUserTokens(any());
    }

    @Test
    void deleteRefreshTokenLooksUpTheHash() {
        when(refreshTokenRepository.findByTokenHash(TokenHasher.sha256(rawToken)))
                .thenReturn(Optional.of(testToken));

        refreshTokenService.deleteRefreshToken(rawToken);

        verify(refreshTokenRepository).delete(testToken);
    }

    @Test
    void deleteUnknownRefreshTokenDoesNothing() {
        when(refreshTokenRepository.findByTokenHash(TokenHasher.sha256("nonexistent-token")))
                .thenReturn(Optional.empty());

        refreshTokenService.deleteRefreshToken("nonexistent-token");

        verify(refreshTokenRepository, never()).delete(any());
    }
}
