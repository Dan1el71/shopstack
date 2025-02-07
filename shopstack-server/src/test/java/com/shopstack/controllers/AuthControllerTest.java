package com.shopstack.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopstack.kafka.NotificationEventProducer;
import com.shopstack.model.dto.auth.ChangePasswordDTO;
import com.shopstack.model.dto.auth.LoginDTO;
import com.shopstack.model.dto.auth.RegisterDTO;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static com.shopstack.utils.Role.ADMIN;
import static com.shopstack.utils.Role.USER;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doNothing;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * Tests {@link AuthController} endpoints.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = AFTER_EACH_TEST_METHOD)
@ActiveProfiles("test")
class AuthControllerTest {

    /**
     * MVC Mock.
     */
    @Autowired
    private MockMvc mvc;

    /**
     * Object mapper.
     */
    @Autowired
    private ObjectMapper objectMapper;

    /**
     * Register DTO.
     */
    private RegisterDTO registerDTO;

    /**
     * Login DTO.
     */
    private LoginDTO loginDTO;

    /**
     * Notification event producer mock.
     */
    @MockBean
    private NotificationEventProducer notificationEventProducer;

    @BeforeEach
    void setup() {
        registerDTO = new RegisterDTO();
        registerDTO.setRole(USER);
        registerDTO.setUsername("test");
        registerDTO.setPassword("Str0ng!Passw0rd");
        registerDTO.setEmail("test@test.test");

        loginDTO = new LoginDTO();
        loginDTO.setUsername("test");
        loginDTO.setPassword("Str0ng!Passw0rd");
    }

    /**
     * Tests that /register endpoint works as expected.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void registerSuccessfulTest() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("user_registered_successfully"));
    }

    /**
     * Tests /register with existing user.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void registerExistingUserTest() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("username_taken"));
    }

    /**
     * Test if an email has no sign, is invalid and is not provided.
     */
    @ParameterizedTest
    @ValueSource(strings = {"nosign_email", "@invalid.mail", ""})
    void registerNoSignEmailTest() throws Exception {
        registerDTO.setEmail("nosign_email");

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("email_is_invalid"));
    }

    /**
     * Tests /register without username.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void registerNoUsername() throws Exception {
        registerDTO.setUsername("");

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'username' && @.message == 'username_is_required')]").exists())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'username' && @.message == 'username_invalid_length')]").exists());
    }

    /**
     * Tests /register without body.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void registerNoRequestBodyTest() throws Exception {
        mvc.perform(post("/api/auth/register")).andExpect(status().isBadRequest()).andReturn();
    }

    /**
     * Tests /register without password.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void registerNoPasswordTest() throws Exception {
        registerDTO.setPassword("");

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password' && @.message == 'password_invalid_length')]").exists())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password' && @.message == 'password_is_required')]").exists());
    }

    /**
     * A short password is rejected even when it is non-blank.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void registerRejectsAWeakPassword() throws Exception {
        registerDTO.setPassword("1234");

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password' && @.message == 'password_invalid_length')]").exists())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password' && @.message == 'password_too_weak')]").exists());
    }

    /**
     * A 12-character password without a symbol is rejected by the complexity rule.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void registerRejectsAPasswordWithoutASymbol() throws Exception {
        registerDTO.setPassword("Password1234");

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password' && @.message == 'password_too_weak')]").exists());
    }

    /**
     * Tests that /login returns an access token and keeps the refresh token in an
     * HttpOnly, SameSite=Strict cookie.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void loginSuccessfulTest() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        MvcResult result = mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value(org.hamcrest.Matchers.containsString("Bearer ")))
                .andExpect(jsonPath("$.accessToken").exists())
                .andExpect(jsonPath("$.refreshToken").value(nullValue()))
                .andReturn();

        assertNotNull(result.getResponse().getCookie("refreshToken"));
        assertNotNull(result.getResponse().getCookie("XSRF-TOKEN"));
        assertTrue(result.getResponse().getHeaders("Set-Cookie").stream()
                .anyMatch(value -> value.contains("HttpOnly") && value.contains("SameSite=Strict")));
    }

    /**
     * Tests /login with a non-existing username.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void usernameDoesntExistTest() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("username_not_found"));
    }

    /**
     * Tests /login without username.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void loginNoUsernameTest() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        loginDTO.setUsername("");

        mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("username"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("username_is_required"));
    }

    /**
     * Tests /login without password.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void loginNoPasswordTest() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        loginDTO.setPassword("");

        mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("password_is_required"));
    }

    /**
     * Tests /register with a username that has invalid length
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void registerUsernameInvalidLengthTest() throws Exception {
        registerDTO.setUsername("gaerghetrhatetaewrvtuaewtgarhgyjaregdwafdawfawfawdawfarhgyjaregdwafdawfawfawdawfarhgyjaregdwafdawfawfawdawfarhgyjaregdwafdawfawfawdawfarhgyjaregdwafdawfawfawdawfwefawefaewfwaefawefawfawfawdawfwefawefaewfwaefawefawfawfawdawfwefawefaewfwaefawefawfawfawdawfwefawefaewfwaefawefawehtyjargeytjgaeRJGYAERKGFHAGERKUGHERUKGHARUKGhgukraehgkuerahkughkurgaehukg");

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("username"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("username_invalid_length"));
    }

    /**
     * Tests /refresh endpoint with valid refresh token.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void refreshTokenSuccessfulTest() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        MvcResult loginResult = mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isOk())
                .andReturn();

        Cookie refreshCookie = loginResult.getResponse().getCookie("refreshToken");
        Cookie csrfCookie = loginResult.getResponse().getCookie("XSRF-TOKEN");
        String oldRefresh = refreshCookie.getValue();
        assertNotNull(oldRefresh);
        assertNotNull(csrfCookie);

        MvcResult refreshResult = mvc.perform(post("/api/auth/refresh")
                .cookie(refreshCookie, csrfCookie)
                .header("X-XSRF-TOKEN", csrfCookie.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").exists())
                .andExpect(jsonPath("$.refreshToken").value(nullValue()))
                .andReturn();

        Cookie rotated = refreshResult.getResponse().getCookie("refreshToken");
        assertNotNull(rotated);
        assertNotEquals(oldRefresh, rotated.getValue());
        assertNotNull(refreshResult.getResponse().getCookie("XSRF-TOKEN"));
    }

    /**
     * A consumed refresh token must be rejected and revoke every token in its family.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void refreshTokenReuseIsRejectedAndRevokesTheFamily() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        MvcResult loginResult = mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isOk())
                .andReturn();

        Cookie loginRefresh = loginResult.getResponse().getCookie("refreshToken");
        Cookie loginCsrf = loginResult.getResponse().getCookie("XSRF-TOKEN");

        MvcResult refreshResult = mvc.perform(post("/api/auth/refresh")
                .cookie(loginRefresh, loginCsrf)
                .header("X-XSRF-TOKEN", loginCsrf.getValue()))
                .andExpect(status().isOk())
                .andReturn();

        Cookie rotatedRefresh = refreshResult.getResponse().getCookie("refreshToken");
        Cookie rotatedCsrf = refreshResult.getResponse().getCookie("XSRF-TOKEN");

        // Replay the consumed token. CSRF is valid, so the failure must come from reuse detection.
        mvc.perform(post("/api/auth/refresh")
                .cookie(loginRefresh, rotatedCsrf)
                .header("X-XSRF-TOKEN", rotatedCsrf.getValue()))
                .andExpect(status().isUnauthorized());

        // The replacement token belongs to the revoked family and is rejected too.
        mvc.perform(post("/api/auth/refresh")
                .cookie(rotatedRefresh, rotatedCsrf)
                .header("X-XSRF-TOKEN", rotatedCsrf.getValue()))
                .andExpect(status().isUnauthorized());
    }

    /**
     * Tests /refresh endpoint with invalid refresh token.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void refreshTokenInvalidTest() throws Exception {
        MvcResult csrfResult = mvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie csrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");

        mvc.perform(post("/api/auth/refresh")
                .cookie(new Cookie("refreshToken", "invalid-token"), csrfCookie)
                .header("X-XSRF-TOKEN", csrfCookie.getValue()))
                .andExpect(status().isUnauthorized());
    }

    /**
     * Tests /logout endpoint.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void logoutSuccessfulTest() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        // Register and login
        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        MvcResult loginResult = mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isOk())
                .andReturn();

        String loginResponse = loginResult.getResponse().getContentAsString();
        String accessToken = objectMapper.readTree(loginResponse).get("accessToken").asText();
        Cookie refreshCookie = loginResult.getResponse().getCookie("refreshToken");
        Cookie csrfCookie = loginResult.getResponse().getCookie("XSRF-TOKEN");

        // Test logout
        mvc.perform(post("/api/auth/logout")
                .cookie(refreshCookie, csrfCookie)
                .header("X-XSRF-TOKEN", csrfCookie.getValue())
                .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("logout_successful"));
    }

    /**
     * Logout bumps the token version, so the access token used for the request is
     * rejected immediately instead of remaining valid for its remaining TTL.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void logoutRevokesTheAccessToken() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        MvcResult loginResult = mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isOk())
                .andReturn();

        String accessToken = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("accessToken").asText();
        Cookie refreshCookie = loginResult.getResponse().getCookie("refreshToken");
        Cookie csrfCookie = loginResult.getResponse().getCookie("XSRF-TOKEN");

        mvc.perform(post("/api/auth/logout")
                .cookie(refreshCookie, csrfCookie)
                .header("X-XSRF-TOKEN", csrfCookie.getValue())
                .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        mvc.perform(get("/api/user/test")
                .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
    }

    /**
     * Changing the password revokes the old access token and both old and new
     * sessions must use the new password.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void passwordChangeRevokesTheOldTokenAndRequiresTheNewPassword() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        MvcResult loginResult = mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isOk())
                .andReturn();
        String accessToken = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("accessToken").asText();

        ChangePasswordDTO change = new ChangePasswordDTO();
        change.setCurrentPassword("Str0ng!Passw0rd");
        change.setNewPassword("N3w!Passw0rd2026");

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/user/test/password")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(change)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("password_changed_successfully"));

        mvc.perform(get("/api/user/test")
                .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isBadRequest());

        loginDTO.setPassword("N3w!Passw0rd2026");
        mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isOk());
    }

    /**
     * The current password is required even with a valid access token.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void passwordChangeRejectsAnInvalidCurrentPassword() throws Exception {
        doNothing().when(notificationEventProducer).sendWelcomeNotificationRequested(anyString());

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO))).andExpect(status().isOk());

        MvcResult loginResult = mvc.perform(post("/api/auth/login").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(loginDTO)))
                .andExpect(status().isOk())
                .andReturn();
        String accessToken = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("accessToken").asText();

        ChangePasswordDTO change = new ChangePasswordDTO();
        change.setCurrentPassword("Wrong!Passw0rd");
        change.setNewPassword("N3w!Passw0rd2026");

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/user/test/password")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(change)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("current_password_invalid"));
    }

    /**
     * Public registration can never create an ADMIN.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    void registerAdminIsForbidden() throws Exception {
        registerDTO.setRole(ADMIN);

        mvc.perform(post("/api/auth/register").contentType(
                APPLICATION_JSON).content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("admin_registration_forbidden"));
    }
}
