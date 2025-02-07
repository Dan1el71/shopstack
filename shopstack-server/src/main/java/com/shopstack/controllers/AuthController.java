package com.shopstack.controllers;

import com.shopstack.model.dto.SuccessDTO;
import com.shopstack.model.dto.auth.AuthResponseDTO;
import com.shopstack.model.dto.auth.LoginDTO;
import com.shopstack.model.dto.auth.RegisterDTO;
import com.shopstack.services.interfaces.AuthService;
import com.shopstack.swagger.SwaggerConfig;
import com.shopstack.swagger.SwaggerHttpStatus;
import com.shopstack.swagger.SwaggerMessages;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import java.time.Duration;

import static com.shopstack.security.SecurityConstants.REFRESH_TOKEN_EXPIRATION;

/**
 * Controller for authentication.
 */
@Tag(name = "1. Authentication/Authorization", description = "These endpoints are used to register/login.")
@SecurityRequirement(name = SwaggerConfig.SECURITY_SCHEME_NAME)
@RestController
@RequestMapping("/api/auth")
@Validated
public class AuthController {

    private static final String REFRESH_COOKIE = "refreshToken";

    /**
     * Authentication/authorization service.
     */
    private final AuthService authService;

    /**
     * CSRF token repository used for the cookie-authenticated endpoints.
     */
    private final CsrfTokenRepository csrfTokenRepository;

    /**
     * Whether auth cookies carry the Secure flag. Enable behind HTTPS.
     */
    private final boolean cookieSecure;

    /**
     * Constructor.
     *
     * @param authService auth service.
     * @param csrfTokenRepository CSRF token repository.
     * @param cookieSecure whether cookies are Secure.
     */
    public AuthController(AuthService authService,
                          CsrfTokenRepository csrfTokenRepository,
                          @Value("${app.auth.cookie-secure:false}") boolean cookieSecure) {
        this.authService = authService;
        this.csrfTokenRepository = csrfTokenRepository;
        this.cookieSecure = cookieSecure;
    }

    /**
     * Issues a CSRF token for the cookie-protected endpoints.
     *
     * @param request HTTP request.
     * @param response HTTP response.
     * @return token value and header name.
     */
    @Operation(summary = "Issues a CSRF token for cookie-protected endpoints.")
    @GetMapping("/csrf")
    public ResponseEntity<Map<String, String>> csrfToken(HttpServletRequest request, HttpServletResponse response) {
        CsrfToken token = csrfTokenRepository.generateToken(request);
        csrfTokenRepository.saveToken(token, request, response);
        return ResponseEntity.ok(Map.of("token", token.getToken(), "headerName", token.getHeaderName()));
    }

    /**
     * Registers a new user.
     *
     * @param registerDTO is the user's data.
     * @return <code>ResponseEntity</code>
     * @throws EntityNotFoundException if role couldn't be found.
     */
    @Operation(summary = "Registers a new user.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = SwaggerHttpStatus.OK, description = SwaggerMessages.USER_SUCCESSFULLY_REGISTERED,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.BAD_REQUEST, description = SwaggerMessages.USERNAME_IS_TAKEN,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.INTERNAL_SERVER_ERROR, description = SwaggerMessages.INTERNAL_SERVER_ERROR,
                    content = @Content)})
    @PostMapping("/register")
    public ResponseEntity<SuccessDTO> register(@Parameter(description = "JSON Object for user's credentials.") @Valid @RequestBody RegisterDTO registerDTO) {
        authService.register(registerDTO);

        SuccessDTO successDTO = new SuccessDTO();
        successDTO.setStatus(200);
        successDTO.setMessage("user_registered_successfully");

        return new ResponseEntity<>(successDTO, HttpStatus.OK);
    }

    /**
     * Login for user.
     *
     * @param loginDTO is the user's data.
     * @return <code>ResponseEntity</code>
     */
    @Operation(summary = "Allows user to login and get his JWT Token.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = SwaggerHttpStatus.OK, description = SwaggerMessages.USER_SIGNED_IN,
                    content = {@Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthResponseDTO.class))}),
            @ApiResponse(responseCode = SwaggerHttpStatus.NOT_FOUND, description = SwaggerMessages.USER_DOES_NOT_EXIST,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.INTERNAL_SERVER_ERROR, description = SwaggerMessages.INTERNAL_SERVER_ERROR,
                    content = @Content)})
    @PostMapping("/login")
    public ResponseEntity<AuthResponseDTO> login(@Parameter(description = "JSON Object for user's credentials.") @Valid @RequestBody LoginDTO loginDTO,
                                                 HttpServletRequest request,
                                                 HttpServletResponse httpResponse) {
        AuthResponseDTO response = authService.login(loginDTO);

        setRefreshCookie(httpResponse, response.getRefreshToken(), REFRESH_TOKEN_EXPIRATION / 1000);
        issueCsrfToken(request, httpResponse);
        // The refresh token lives only in the HttpOnly cookie.
        response.setRefreshToken(null);

        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    /**
     * Refresh access token and rotate the refresh token.
     *
     * @return <code>ResponseEntity</code> with new access token.
     */
    @Operation(summary = "Refreshes the access token using a refresh token.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = SwaggerHttpStatus.OK, description = SwaggerMessages.TOKEN_REFRESHED,
                    content = {@Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthResponseDTO.class))}),
            @ApiResponse(responseCode = SwaggerHttpStatus.UNAUTHORIZED, description = SwaggerMessages.INVALID_REFRESH_TOKEN,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.INTERNAL_SERVER_ERROR, description = SwaggerMessages.INTERNAL_SERVER_ERROR,
                    content = @Content)})
    @PostMapping("/refresh")
    public ResponseEntity<AuthResponseDTO> refreshToken(HttpServletRequest request, HttpServletResponse httpResponse) {
        String refreshToken = readRefreshCookie(request);

        if (refreshToken == null) {
            return new ResponseEntity<>(HttpStatus.UNAUTHORIZED);
        }

        try {
            AuthResponseDTO tokens = authService.refreshAccessToken(refreshToken);

            setRefreshCookie(httpResponse, tokens.getRefreshToken(), REFRESH_TOKEN_EXPIRATION / 1000);
            issueCsrfToken(request, httpResponse);
            tokens.setRefreshToken(null);

            return new ResponseEntity<>(tokens, HttpStatus.OK);
        } catch (RuntimeException e) {
            clearRefreshCookie(httpResponse);
            return new ResponseEntity<>(HttpStatus.UNAUTHORIZED);
        }
    }

    /**
     * Logout user.
     *
     * @param authentication is the authentication object.
     * @return <code>ResponseEntity</code>
     */
    @Operation(summary = "Logs out the user and invalidates their refresh tokens.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = SwaggerHttpStatus.OK, description = SwaggerMessages.LOGOUT_SUCCESSFUL,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.UNAUTHORIZED, description = SwaggerMessages.UNAUTHORIZED,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.INTERNAL_SERVER_ERROR, description = SwaggerMessages.INTERNAL_SERVER_ERROR,
                    content = @Content)})
    @PostMapping("/logout")
    public ResponseEntity<SuccessDTO> logout(Authentication authentication, HttpServletRequest request,
                                             HttpServletResponse httpResponse) {
        if (authentication != null && authentication.isAuthenticated()) {
            authService.logout(authentication.getName());
        }

        clearRefreshCookie(httpResponse);
        csrfTokenRepository.saveToken(null, request, httpResponse);

        SuccessDTO successDTO = new SuccessDTO();
        successDTO.setStatus(200);
        successDTO.setMessage("logout_successful");

        return new ResponseEntity<>(successDTO, HttpStatus.OK);
    }

    private String readRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (REFRESH_COOKIE.equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }

    private void setRefreshCookie(HttpServletResponse response, String value, long maxAgeSeconds) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/")
                .maxAge(Duration.ofSeconds(maxAgeSeconds))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/")
                .maxAge(Duration.ZERO)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void issueCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        CsrfToken token = csrfTokenRepository.generateToken(request);
        csrfTokenRepository.saveToken(token, request, response);
    }
}
