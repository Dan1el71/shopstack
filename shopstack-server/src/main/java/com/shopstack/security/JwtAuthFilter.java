package com.shopstack.security;

import com.shopstack.model.User;
import com.shopstack.repositories.UserRepository;
import com.shopstack.utils.UserStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

import static com.shopstack.security.SecurityConstants.AUTH_HEADER;
import static com.shopstack.security.SecurityConstants.JWT_HEADER;

/**
 * JWT Auth Filter.
 *
 * <p>A signature-valid token is not enough to authenticate a request. The filter
 * also checks that the account is still {@code ACTIVE} and that the {@code tv}
 * claim matches the user's current token version. Logout, password changes and
 * administrative role/status changes increment that version, which revokes every
 * access token issued before the change instead of waiting for expiry.</p>
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final Logger LOGGER = LoggerFactory.getLogger(JwtAuthFilter.class);

    /**
     * JWT Token generator.
     */
    private final JwtProvider tokenGenerator;

    /**
     * Custom user details service.
     */
    private final CustomUserDetailsService customUserDetailsService;

    /**
     * User repository, used for the revocation check.
     */
    private final UserRepository userRepository;

    /**
     * Constructor.
     *
     * @param tokenGenerator           is the token generator.
     * @param customUserDetailsService is the service that deals with user's details.
     * @param userRepository           is the repository used to check token version and status.
     */
    public JwtAuthFilter(JwtProvider tokenGenerator, CustomUserDetailsService customUserDetailsService,
                         UserRepository userRepository) {
        this.tokenGenerator = tokenGenerator;
        this.customUserDetailsService = customUserDetailsService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String token = this.getJWTFromRequest(request);

        if (StringUtils.hasText(token)) {
            try {
                if (tokenGenerator.validateToken(token) && isTokenCurrent(token)) {
                    String username = tokenGenerator.getUsernameFromJWT(token);

                    UserDetails userDetails = customUserDetailsService.loadUserByUsername(username);
                    UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());

                    authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                    SecurityContextHolder.getContext().setAuthentication(authenticationToken);
                } else {
                    SecurityContextHolder.clearContext();
                }
            } catch (RuntimeException e) {
                // A token that passed signature checks but references a deleted user
                // (or expires between validation and parsing) must not become a 500.
                LOGGER.debug("Ignoring unusable bearer token: {}", e.getMessage());
                SecurityContextHolder.clearContext();
            }
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Returns whether the token was issued for the account's current version and
     * the account is still allowed to authenticate.
     */
    private boolean isTokenCurrent(String token) {
        String username = tokenGenerator.getUsernameFromJWT(token);
        User user = userRepository.findByUsername(username).orElse(null);
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            return false;
        }
        return user.getTokenVersion() == tokenGenerator.getTokenVersion(token);
    }

    /**
     * Extracts JWT token from request.
     *
     * @param request is the client's request.
     * @return JWT Token.
     */
    private String getJWTFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader(AUTH_HEADER);

        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith(JWT_HEADER)) {
            return bearerToken.substring(7);
        }

        return null;
    }
}
