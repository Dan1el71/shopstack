package com.shopstack.services;

import com.shopstack.exceptions.UserDoesntExistException;
import com.shopstack.exceptions.UsernameAlreadyTakenException;
import com.shopstack.kafka.NotificationEventProducer;
import com.shopstack.model.Cart;
import com.shopstack.model.RefreshToken;
import com.shopstack.model.Role;
import com.shopstack.model.User;
import com.shopstack.model.dto.auth.AuthResponseDTO;
import com.shopstack.model.dto.auth.LoginDTO;
import com.shopstack.model.dto.auth.RegisterDTO;
import com.shopstack.repositories.RoleRepository;
import com.shopstack.repositories.UserRepository;
import com.shopstack.security.JwtProvider;
import com.shopstack.services.interfaces.AuthService;
import com.shopstack.services.interfaces.CartService;
import com.shopstack.services.interfaces.RefreshTokenService;
import jakarta.persistence.EntityNotFoundException;
import lombok.AllArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static com.shopstack.utils.Role.ADMIN;
import static com.shopstack.utils.Role.SELLER;
import static com.shopstack.utils.Role.USER;

/**
 * Implementation for {@link AuthService}
 */
@AllArgsConstructor
@Service
public class AuthServiceImpl implements AuthService {

    /**
     * Authentication manager.
     */
    private final AuthenticationManager authenticationManager;

    /**
     * Users' repository.
     */
    private final UserRepository userRepository;

    /**
     * Roles' repository.
     */
    private final RoleRepository roleRepository;

    /**
     * Password encoder.
     */
    private final PasswordEncoder passwordEncoder;

    /**
     * JWT Token generator.
     */
    private final JwtProvider jwtProvider;

    /**
     * Cart service.
     */
    private final CartService cartService;

    /**
     * Refresh token service.
     */
    private final RefreshTokenService refreshTokenService;

    /**
     * Kafka Notification producer.
     */
    private final NotificationEventProducer notificationEventProducer;

    /**
     * Revokes access and refresh tokens for security-sensitive account changes.
     */
    private final TokenRevocationService tokenRevocationService;

    /**
     * Registers the user. ADMIN can never be chosen from the public endpoint.
     */
    @Override
    public void register(RegisterDTO registerDTO) {
        if (userRepository.existsByUsername(registerDTO.getUsername())) { // NOSONAR - The user repository cannot be null.
            throw new UsernameAlreadyTakenException("username_taken");
        }

        User user = new User();
        user.setUsername(registerDTO.getUsername());
        user.setEmail(registerDTO.getEmail());
        user.setPassword(passwordEncoder.encode(registerDTO.getPassword()));

        com.shopstack.utils.Role requested = registerDTO.getRole() == null ? USER : registerDTO.getRole();
        if (requested == ADMIN) {
            throw new AccessDeniedException("admin_registration_forbidden");
        }
        if (requested != USER && requested != SELLER) {
            throw new AccessDeniedException("role_not_allowed");
        }

        Optional<Role> roleOptional = roleRepository.findByName(requested.name());

        if (roleOptional.isPresent()) {
            Role role = roleOptional.get();
            user.setRoles(new HashSet<>(List.of(role)));
        } else {
            throw new EntityNotFoundException("role_not_found");
        }

        Cart cart = new Cart();
        cartService.save(cart);
        userRepository.save(user);

        user.setCart(cart);
        userRepository.save(user);

        cart.setUser(user);
        cartService.save(cart);

        notificationEventProducer.sendWelcomeNotificationRequested(user.getEmail());
    }

    /**
     * Logins the user.
     *
     * @param loginDTO is the login DTO.
     * @return AuthResponseDTO with access and refresh tokens.
     */
    @Override
    public AuthResponseDTO login(LoginDTO loginDTO) {
        if (!userRepository.existsByUsername(loginDTO.getUsername())) {
            throw new UserDoesntExistException("username_not_found");
        }

        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(loginDTO.getUsername(), loginDTO.getPassword()));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        User user = userRepository.findByUsername(loginDTO.getUsername())
                .orElseThrow(() -> new UserDoesntExistException("username_not_found"));

        String accessToken = jwtProvider.generateToken(authentication, user.getTokenVersion());
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(user);

        return new AuthResponseDTO(accessToken, refreshToken.getRawToken());
    }

    /**
     * Refreshes the access token and rotates the refresh token.
     *
     * @param refreshToken the current refresh token.
     * @return new access and refresh tokens.
     */
    @Override
    public AuthResponseDTO refreshAccessToken(String refreshToken) {
        RefreshToken rotated = refreshTokenService.rotateRefreshToken(refreshToken);
        User user = rotated.getUser();

        Collection<GrantedAuthority> authorities = user.getRoles().stream()
                .map(role -> new SimpleGrantedAuthority(role.getName()))
                .collect(Collectors.toList());

        Authentication authentication = new UsernamePasswordAuthenticationToken(
                user.getUsername(), null, authorities);

        return new AuthResponseDTO(
                jwtProvider.generateToken(authentication, user.getTokenVersion()),
                rotated.getRawToken());
    }

    /**
     * Logs out the user by revoking their refresh tokens and bumping the access
     * token version, so the bearer token used for this request cannot be replayed.
     *
     * @param username the username.
     */
    @Override
    public void logout(String username) {
        tokenRevocationService.revokeAllSessions(username);
    }
}
