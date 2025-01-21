package com.shopstack.security;

import com.shopstack.repositories.UserRepository;
import com.shopstack.utils.Role;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Security configuration.
 *
 * <p>The access token travels in the Authorization header. The only cookie used for
 * authentication is the refresh token, so CSRF protection is required exactly for
 * the two cookie-only endpoints: refresh and logout.</p>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * Endpoints for Swagger UI.
     */
    private static final String[] SWAGGER_WHITELIST = {
            "/v2/api-docs",
            "/swagger-resources",
            "/swagger-resources/**",
            "/configuration/ui",
            "/configuration/security",
            "/swagger-ui.html",
            "/webjars/**",
            "/v3/api-docs/**",
            "/swagger-ui/**"
    };

    /**
     * Actuator endpoints that are safe to expose anonymously. Everything else
     * under {@code /actuator/} (metrics, prometheus, env, heapdump) is restricted
     * to the private network that Prometheus scrapes from.
     */
    private static final String[] ACTUATOR_PUBLIC_ENDPOINTS = {
        "/actuator/health",
        "/actuator/health/**",
        "/actuator/info"
    };

    /**
     * All Actuator endpoints, including the operational ones.
     */
    private static final String ACTUATOR_ALL_ENDPOINTS = "/actuator/**";

    /**
     * Matches peers on private/loopback networks.
     */
    private static final RequestMatcher INTERNAL_NETWORK = new InternalNetworkRequestMatcher();

    /**
     * Error dispatch. Without this, an unexpected 5xx is re-dispatched to a
     * protected /error endpoint and the client receives a misleading 401.
     */
    private static final String[] ERROR_WHITELIST = {
        "/error"
    };

    /**
     * Regex for all the endpoints related to authentication/authorization.
     */
    private static final String AUTH_ALL_ENDPOINTS = "/api/auth/**";

    /**
     * Regex for all the endpoints related to products.
     */
    private static final String PRODUCTS_ALL_ENDPOINTS = "/api/product/**";

    /**
     * Regex for all the endpoints related to cart items.
     */
    private static final String CART_ITEMS_ALL_ENDPOINTS = "/api/cartItem/**";

    /**
     * Regex for all the endpoints related to categories.
     */
    private static final String CATEGORIES_ALL_ENDPOINTS = "/api/categories/**";

    /**
     * Regex for all the endpoints related to orders.
     */
    private static final String ORDERS_ALL_ENDPOINTS = "/api/order/**";

    /**
     * Regex for all the endpoints related to payments.
     */
    private static final String PAYMENTS_ALL_ENDPOINTS = "/api/payment/**";

    /**
     * Regex for all the endpoints related to users.
     */
    private static final String USERS_ALL_ENDPOINTS = "/api/user/**";

    /**
     * Regex for all the endpoints related to carts.
     */
    private static final String CARTS_ALL_ENDPOINTS = "/api/cart/**";

    /**
     * Administrative endpoints.
     */
    private static final String ADMIN_ALL_ENDPOINTS = "/api/admin/**";

    /**
     * Return requests. Customers open them; sellers and admins decide them.
     */
    private static final String RETURNS_ALL_ENDPOINTS = "/api/returns/**";

    /**
     * Promotions. Buyers validate codes against their cart; administration lives
     * under /api/admin/promotions and is covered by the admin matcher.
     */
    private static final String PROMOTIONS_ALL_ENDPOINTS = "/api/promotions/**";

    /**
     * Adds a product to the authenticated user's cart. It mutates state, so it must
     * be a POST and it is reserved for the buyer-facing roles.
     */
    private static final String PRODUCT_ADD_TO_CART_ENDPOINT = "/api/product/*/add";

    /**
     * Jwt Auth Entry Point to handle exceptions.
     */
    private final JwtAuthEntryPoint jwtAuthEntryPoint;

    /**
     * JWT Token generator.
     */
    private final JwtProvider tokenGenerator;

    /**
     * Custom user details service.
     */
    private final CustomUserDetailsService customUserDetailsService;

    /**
     * Users' repository, used by the access-token revocation check.
     */
    private final UserRepository userRepository;

    /**
     * Constructor.
     *
     * @param jwtAuthEntryPoint        is the auth entry point.
     * @param tokenGenerator           is the token generator.
     * @param customUserDetailsService is the service that deals with user's details.
     * @param userRepository           is the users' repository.
     */
    public SecurityConfig(JwtAuthEntryPoint jwtAuthEntryPoint, JwtProvider tokenGenerator,
                          CustomUserDetailsService customUserDetailsService,
                          UserRepository userRepository) {
        this.jwtAuthEntryPoint = jwtAuthEntryPoint;
        this.tokenGenerator = tokenGenerator;
        this.customUserDetailsService = customUserDetailsService;
        this.userRepository = userRepository;
    }

    /**
     * Security filter.
     *
     * @param http is the Http Security config object.
     * @param csrfTokenRepository cookie-backed CSRF token repository.
     * @return Security Filter Chain.
     * @throws Exception if certain settings couldn't be changed.
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, CsrfTokenRepository csrfTokenRepository) throws Exception {
        RequestMatcher cookieProtectedEndpoints = request -> {
            String path = request.getRequestURI();
            return "/api/auth/refresh".equals(path) || "/api/auth/logout".equals(path);
        };

        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        .ignoringRequestMatchers(request -> !cookieProtectedEndpoints.matches(request)))
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .authenticationEntryPoint(jwtAuthEntryPoint))
                .sessionManagement(sessionManagement -> sessionManagement
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .logout(logout -> logout.disable())
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.POST, AUTH_ALL_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.GET, AUTH_ALL_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.GET, PRODUCTS_ALL_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.GET, CATEGORIES_ALL_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.POST, USERS_ALL_ENDPOINTS)
                        .hasAnyAuthority(Role.USER.name(), Role.SELLER.name(), Role.ADMIN.name())
                        .requestMatchers(HttpMethod.PUT, USERS_ALL_ENDPOINTS)
                        .hasAnyAuthority(Role.USER.name(), Role.SELLER.name(), Role.ADMIN.name())
                        .requestMatchers(CART_ITEMS_ALL_ENDPOINTS).hasAnyAuthority(Role.SELLER.name(), Role.USER.name())
                        .requestMatchers(ORDERS_ALL_ENDPOINTS).hasAnyAuthority(Role.USER.name())
                        .requestMatchers(PAYMENTS_ALL_ENDPOINTS).hasAnyAuthority(Role.USER.name())
                        .requestMatchers(CARTS_ALL_ENDPOINTS).hasAnyAuthority(Role.USER.name())
                        .requestMatchers(PROMOTIONS_ALL_ENDPOINTS)
                        .hasAnyAuthority(Role.USER.name(), Role.SELLER.name())
                        .requestMatchers(HttpMethod.POST, PRODUCT_ADD_TO_CART_ENDPOINT).hasAnyAuthority(Role.USER.name(), Role.SELLER.name())
                        .requestMatchers(HttpMethod.POST, PRODUCTS_ALL_ENDPOINTS).hasAuthority(Role.SELLER.name())
                        .requestMatchers(HttpMethod.PUT, PRODUCTS_ALL_ENDPOINTS).hasAuthority(Role.SELLER.name())
                        .requestMatchers(HttpMethod.DELETE, PRODUCTS_ALL_ENDPOINTS).hasAuthority(Role.SELLER.name())
                        .requestMatchers(HttpMethod.POST, "/api/returns").hasAuthority(Role.USER.name())
                        .requestMatchers(HttpMethod.GET, "/api/returns/my").hasAuthority(Role.USER.name())
                        .requestMatchers(RETURNS_ALL_ENDPOINTS)
                        .hasAnyAuthority(Role.USER.name(), Role.SELLER.name(), Role.ADMIN.name())
                        .requestMatchers(ADMIN_ALL_ENDPOINTS).hasAuthority(Role.ADMIN.name())
                        .requestMatchers(SWAGGER_WHITELIST).permitAll()
                        .requestMatchers(ACTUATOR_PUBLIC_ENDPOINTS).permitAll()
                        .requestMatchers(ACTUATOR_ALL_ENDPOINTS).access((authentication, context) ->
                                new AuthorizationDecision(INTERNAL_NETWORK.matches(context.getRequest())))
                        .requestMatchers(ERROR_WHITELIST).permitAll()
                        .anyRequest()
                        .authenticated());
        // Only JWT (Authorization header) and the refresh cookie authenticate
        // requests. HTTP Basic would bypass token expiry and revocation.

        http.addFilterBefore(jwtAuthenticationFilter(), UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Cookie-backed CSRF tokens. The UI can read the cookie and mirror it in the
     * {@code X-XSRF-TOKEN} header.
     *
     * @return token repository.
     */
    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookiePath("/");
        return repository;
    }

    /**
     * Gives the authentication manager.
     *
     * @param authenticationConfiguration is the auth configuration.
     * @return authentication manager.
     * @throws Exception if manager couldn't be obtained.
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authenticationConfiguration) throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    /**
     * Generates an BCrypt password encoder.
     *
     * @return an BCrypt password encoder.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public JwtAuthFilter jwtAuthenticationFilter() {
        return new JwtAuthFilter(tokenGenerator, customUserDetailsService, userRepository);
    }
}
