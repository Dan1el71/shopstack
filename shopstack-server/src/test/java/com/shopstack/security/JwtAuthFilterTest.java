package com.shopstack.security;

import com.shopstack.model.User;
import com.shopstack.repositories.UserRepository;
import com.shopstack.utils.UserStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

/**
 * The filter must reject signature-valid tokens after logout, password/role
 * changes or account disablement.
 */
@ExtendWith(MockitoExtension.class)
class JwtAuthFilterTest {

    @Mock
    private JwtProvider jwtProvider;

    @Mock
    private CustomUserDetailsService customUserDetailsService;

    @Mock
    private UserRepository userRepository;

    private JwtAuthFilter filter;
    private User user;

    @BeforeEach
    void setUp() {
        filter = new JwtAuthFilter(jwtProvider, customUserDetailsService, userRepository);
        SecurityContextHolder.clearContext();

        user = new User();
        user.setId(1L);
        user.setUsername("buyer");
        user.setTokenVersion(2L);
        user.setStatus(UserStatus.ACTIVE);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void acceptsATokenWhoseVersionMatchesTheAccount() throws Exception {
        UserDetails details = new org.springframework.security.core.userdetails.User(
                "buyer", "password", List.of());
        when(jwtProvider.validateToken("token")).thenReturn(true);
        when(jwtProvider.getUsernameFromJWT("token")).thenReturn("buyer");
        when(jwtProvider.getTokenVersion("token")).thenReturn(2L);
        when(userRepository.findByUsername("buyer")).thenReturn(Optional.of(user));
        when(customUserDetailsService.loadUserByUsername("buyer")).thenReturn(details);

        filter.doFilter(requestWithToken(), new MockHttpServletResponse(), new MockFilterChain());

        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        assertNotNull(SecurityContextHolder.getContext().getAuthentication().getPrincipal());
    }

    @Test
    void rejectsAnAccessTokenRevokedByAVersionBump() throws Exception {
        when(jwtProvider.validateToken("token")).thenReturn(true);
        when(jwtProvider.getUsernameFromJWT("token")).thenReturn("buyer");
        when(jwtProvider.getTokenVersion("token")).thenReturn(1L);
        when(userRepository.findByUsername("buyer")).thenReturn(Optional.of(user));

        filter.doFilter(requestWithToken(), new MockHttpServletResponse(), new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void rejectsEveryTokenOfADisabledAccount() throws Exception {
        user.setStatus(UserStatus.DISABLED);
        when(jwtProvider.validateToken("token")).thenReturn(true);
        when(jwtProvider.getUsernameFromJWT("token")).thenReturn("buyer");
        when(userRepository.findByUsername("buyer")).thenReturn(Optional.of(user));

        filter.doFilter(requestWithToken(), new MockHttpServletResponse(), new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    private MockHttpServletRequest requestWithToken() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer token");
        return request;
    }
}
