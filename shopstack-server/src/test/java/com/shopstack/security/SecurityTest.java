package com.shopstack.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.BeforeEach;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests for security part of the application.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityTest {

    /**
     * MVC Mock.
     */
    @Autowired
    private MockMvc mvc;

    @Autowired
    private FilterChainProxy filterChainProxy;

    /**
     * Test that any endpoint and request that is not specified in {@link SecurityConfig}
     * is secured and responds with 401 when requested without a JWT token.
     *
     * @throws Exception if something goes wrong.
     */
    @BeforeEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void httpBasicIsNotPartOfTheFilterChain() {
        boolean basicEnabled = filterChainProxy.getFilterChains().stream()
                .flatMap(chain -> chain.getFilters().stream())
                .anyMatch(BasicAuthenticationFilter.class::isInstance);
        assertTrue(!basicEnabled, "HTTP Basic must stay disabled; JWT and cookies are the only mechanisms");
    }

    @Test
    void forgedBearerTokenIsRejectedWithUnauthorized() throws Exception {
        mvc.perform(get("/api/cartItem")
                        .queryParam("username", "someone")
                        .header("Authorization", "Bearer not-a-real-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anyRequestIsSecuredTest() throws Exception {
        mvc.perform(delete("/api/cartItem/1"))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    assertTrue(status == 401 || status == 403,
                            "unauthenticated request must be rejected, got " + status);
                });
    }

    @Test
    void userInformationIsNotPublicTest() throws Exception {
        mvc.perform(get("/api/user/seller"))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    assertTrue(status == 401 || status == 403,
                            "user information must not be public, got " + status);
                });
    }

    @Test
    void addingToCartIsPostOnlyTest() throws Exception {
        mvc.perform(get("/api/product/1/add").queryParam("quantity", "1"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void addingToCartRequiresAuthenticationTest() throws Exception {
        mvc.perform(post("/api/product/1/add").queryParam("quantity", "1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void actuatorHealthAndInfoArePublic() throws Exception {
        mvc.perform(get("/actuator/health").with(request -> {
                    request.setRemoteAddr("203.0.113.10");
                    return request;
                }))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    assertTrue(status != 401 && status != 403,
                            "health must be public even when a dependency is down, got " + status);
                });
        mvc.perform(get("/actuator/info").with(request -> {
                    request.setRemoteAddr("203.0.113.10");
                    return request;
                }))
                .andExpect(status().isOk());
    }

    @Test
    void actuatorMetricsAreNotPublic() throws Exception {
        mvc.perform(get("/actuator/metrics").with(request -> {
                    request.setRemoteAddr("203.0.113.10");
                    return request;
                }))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    assertTrue(status == 401 || status == 403,
                            "management metrics must not be public, got " + status);
                });
        mvc.perform(get("/actuator/prometheus").with(request -> {
                    request.setRemoteAddr("203.0.113.10");
                    return request;
                }))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    assertTrue(status == 401 || status == 403,
                            "the scrape endpoint must not be public, got " + status);
                });
    }

    @Test
    void managementMetricsAreAvailableToThePrivateNetwork() throws Exception {
        mvc.perform(get("/actuator/metrics").with(request -> {
                    request.setRemoteAddr("172.18.0.7");
                    return request;
                }))
                .andExpect(status().isOk());
    }
}
