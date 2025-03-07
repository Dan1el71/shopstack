package com.shopstack.it;

import io.restassured.http.Cookie;
import io.restassured.response.Response;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;

/**
 * Register / login / refresh / logout, plus the security rules protecting the API.
 */
class AuthIT extends AbstractIT {

    @Test
    void registeredUserCanLogInAndUseTheAccessToken() {
        String username = unique("buyer");
        register("USER", username, PASSWORD);

        String accessToken = login(username, PASSWORD);

        assertThat(accessToken).isNotBlank();
        api(accessToken)
                .queryParam("username", username)
                .get("/cartItem")
                .then()
                .statusCode(200)
                .body("totalItems", equalTo(0));
    }

    @Test
    void registrationReturnsSuccessPayload() {
        String username = unique("buyer");

        Map<String, Object> body = new HashMap<>();
        body.put("role", "USER");
        body.put("email", username + "@shopstack.test");
        body.put("username", username);
        body.put("password", PASSWORD);

        api().body(body)
                .post("/auth/register")
                .then()
                .statusCode(200)
                .body("status", equalTo(200))
                .body("message", equalTo("user_registered_successfully"));
    }

    @Test
    void registeringAdminFromThePublicEndpointIsForbidden() {
        String username = unique("admin");

        Map<String, Object> body = new HashMap<>();
        body.put("role", "ADMIN");
        body.put("email", username + "@shopstack.test");
        body.put("username", username);
        body.put("password", PASSWORD);

        api().body(body)
                .post("/auth/register")
                .then()
                .statusCode(403)
                .body("error", equalTo("admin_registration_forbidden"));
    }

    @Test
    void duplicateUsernameIsRejectedWithConflict() {
        String username = unique("buyer");
        register("USER", username, PASSWORD);

        Map<String, Object> duplicate = new HashMap<>();
        duplicate.put("role", "USER");
        duplicate.put("email", unique("other") + "@shopstack.test");
        duplicate.put("username", username);
        duplicate.put("password", PASSWORD);

        api().body(duplicate)
                .post("/auth/register")
                .then()
                .statusCode(409)
                .body("status", equalTo(409))
                .body("error", equalTo("username_taken"));
    }

    @Test
    void registrationValidatesRequiredFields() {
        Map<String, Object> body = new HashMap<>();
        body.put("role", "USER");
        body.put("email", "not-an-email");
        body.put("username", "ab");
        body.put("password", "");

        api().body(body)
                .post("/auth/register")
                .then()
                .statusCode(400)
                .body("fieldErrors", notNullValue());
    }

    @Test
    void loginReturnsJwtAndHttpOnlyRefreshCookie() {
        String username = unique("buyer");
        register("USER", username, PASSWORD);

        Response response = api()
                .body(Map.of("username", username, "password", PASSWORD))
                .post("/auth/login")
                .then()
                .statusCode(200)
                .body("accessToken", notNullValue())
                .body("refreshToken", nullValue())
                .body("tokenType", startsWith("Bearer"))
                .extract().response();

        Cookie refreshCookie = response.getDetailedCookie("refreshToken");
        assertThat(refreshCookie).isNotNull();
        assertThat(refreshCookie.getValue()).isNotBlank();
        assertThat(refreshCookie.isHttpOnly()).isTrue();
        assertThat(response.getCookie("XSRF-TOKEN")).isNotBlank();
        // There are two Set-Cookie headers (refresh + CSRF); getHeader() returns
        // only one of them, so inspect every value.
        assertThat(response.getHeaders().getValues("Set-Cookie"))
                .anyMatch(value -> value.contains("SameSite=Strict"));
    }

    @Test
    void loginWithWrongPasswordIsRejected() {
        String username = unique("buyer");
        register("USER", username, PASSWORD);

        api().body(Map.of("username", username, "password", "wrong-password"))
                .post("/auth/login")
                .then()
                .statusCode(400);
    }

    @Test
    void loginWithUnknownUserReturnsNotFound() {
        api().body(Map.of("username", unique("ghost"), "password", PASSWORD))
                .post("/auth/login")
                .then()
                .statusCode(404)
                .body("error", equalTo("username_not_found"));
    }

    @Test
    void refreshRotatesTheCookieAndIssuesANewUsableAccessToken() {
        String username = unique("buyer");
        register("USER", username, PASSWORD);

        Response loginResponse = loginResponse(username, PASSWORD);
        String refreshToken = loginResponse.getCookie("refreshToken");
        String csrf = loginResponse.getCookie("XSRF-TOKEN");

        Response refreshResponse = refreshRequest(refreshToken, csrf)
                .post("/auth/refresh")
                .then()
                .statusCode(200)
                .body("accessToken", notNullValue())
                .body("refreshToken", nullValue())
                .extract().response();

        assertThat(refreshResponse.getCookie("refreshToken")).isNotEqualTo(refreshToken);

        String refreshedToken = refreshResponse.path("accessToken");
        api(refreshedToken)
                .queryParam("username", username)
                .get("/cartItem")
                .then()
                .statusCode(200);
    }

    @Test
    void replayingAConsumedRefreshTokenRevokesTheFamily() {
        String username = unique("buyer");
        register("USER", username, PASSWORD);

        Response loginResponse = loginResponse(username, PASSWORD);
        String originalRefresh = loginResponse.getCookie("refreshToken");
        String originalCsrf = loginResponse.getCookie("XSRF-TOKEN");

        Response rotated = refreshRequest(originalRefresh, originalCsrf)
                .post("/auth/refresh")
                .then().statusCode(200).extract().response();
        String rotatedRefresh = rotated.getCookie("refreshToken");
        String rotatedCsrf = rotated.getCookie("XSRF-TOKEN");

        // Replaying the consumed token is rejected and revokes the whole family.
        refreshRequest(originalRefresh, rotatedCsrf).post("/auth/refresh").then().statusCode(401);
        refreshRequest(rotatedRefresh, rotatedCsrf).post("/auth/refresh").then().statusCode(401);
    }

    @Test
    void refreshWithoutCookieIsUnauthorized() {
        String csrf = csrfToken();

        given()
                .contentType("application/json")
                .cookie("XSRF-TOKEN", csrf)
                .header("X-XSRF-TOKEN", csrf)
                .post("/auth/refresh")
                .then()
                .statusCode(401);
    }

    @Test
    void refreshWithoutCsrfTokenIsForbidden() {
        String username = unique("buyer");
        register("USER", username, PASSWORD);
        Response loginResponse = loginResponse(username, PASSWORD);

        given()
                .contentType("application/json")
                .cookie("refreshToken", loginResponse.getCookie("refreshToken"))
                .post("/auth/refresh")
                .then()
                // Spring Security translates an anonymous AccessDenied (CSRF
                // failure before authentication) into 401; both statuses reject
                // the request without the token.
                .statusCode(anyOf(is(401), is(403)));
    }

    @Test
    void logoutRevokesTheRefreshToken() {
        String username = unique("buyer");
        register("USER", username, PASSWORD);

        Response loginResponse = loginResponse(username, PASSWORD);
        String accessToken = loginResponse.path("accessToken");
        String refreshToken = loginResponse.getCookie("refreshToken");
        String csrf = loginResponse.getCookie("XSRF-TOKEN");

        api(accessToken)
                .cookie("refreshToken", refreshToken)
                .cookie("XSRF-TOKEN", csrf)
                .header("X-XSRF-TOKEN", csrf)
                .post("/auth/logout")
                .then().statusCode(200);

        String freshCsrf = csrfToken();
        refreshRequest(refreshToken, freshCsrf).post("/auth/refresh").then().statusCode(401);
    }

    @Test
    void anonymousRequestToProtectedEndpointIsUnauthorized() {
        api()
                .queryParam("username", unique("someone"))
                .get("/cartItem")
                .then()
                .statusCode(401);
    }

    @Test
    void forgedAccessTokenIsRejected() {
        api("not-a-real-jwt")
                .queryParam("username", unique("someone"))
                .get("/cartItem")
                .then()
                .statusCode(401);
    }

    private Response loginResponse(String username, String password) {
        return api()
                .body(Map.of("username", username, "password", password))
                .post("/auth/login")
                .then().statusCode(200)
                .extract().response();
    }

    private io.restassured.specification.RequestSpecification refreshRequest(String refreshToken, String csrf) {
        return given()
                .contentType("application/json")
                .cookie("refreshToken", refreshToken)
                .cookie("XSRF-TOKEN", csrf)
                .header("X-XSRF-TOKEN", csrf);
    }

    private String csrfToken() {
        return api()
                .get("/auth/csrf")
                .then().statusCode(200)
                .extract().path("token");
    }
}
