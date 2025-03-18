package com.shopstack.it;

import io.restassured.path.json.JsonPath;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.equalTo;

/**
 * Promotion administration, server-side quoting and checkout application.
 */
class PromotionIT extends AbstractIT {

    @Test
    void checkoutAppliesAPercentageCouponAndEnforcesThePerUserLimit() {
        Account admin = newAdminAccount();
        String code = unique("SAVE10").toUpperCase();

        Map<String, Object> promotion = new HashMap<>();
        promotion.put("code", code.toLowerCase());
        promotion.put("type", "PERCENTAGE");
        promotion.put("value", 10.00);
        promotion.put("minimumOrderAmount", 5.00);
        promotion.put("maxRedemptionsPerUser", 1);
        promotion.put("active", true);
        given().contentType("application/json").accept("application/json")
                .header("Authorization", "Bearer " + admin.accessToken())
                .body(promotion)
                .post("/admin/promotions")
                .then().statusCode(201)
                .body("code", equalTo(code));

        Account seller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        long productId = createProduct(seller.accessToken(), unique("Coupon product"), 50.00);
        addToCart(buyer.accessToken(), productId, 1);

        JsonPath quote = api(buyer.accessToken())
                .body(Map.of("code", code.toLowerCase()))
                .post("/promotions/quote")
                .then().statusCode(200)
                .body("code", equalTo(code))
                .extract().jsonPath();
        assertThat(quote.getDouble("subtotalAmount")).isCloseTo(50.00, within(0.001));
        assertThat(quote.getDouble("discountAmount")).isCloseTo(5.00, within(0.001));
        assertThat(quote.getDouble("totalAmount")).isCloseTo(45.00, within(0.001));

        long orderId = api(buyer.accessToken())
                .header("Idempotency-Key", unique("coupon-order"))
                .body(Map.of("promotionCode", code.toLowerCase()))
                .post("/order")
                .then().statusCode(200)
                .extract().jsonPath().getLong("id");

        Map<String, Object> order = orderById(buyer.accessToken(), orderId);
        assertThat(((Number) order.get("totalAmount")).doubleValue()).isCloseTo(45.00, within(0.001));
        assertThat(((Number) order.get("discountAmount")).doubleValue()).isCloseTo(5.00, within(0.001));
        assertThat(order.get("promotionCode")).isEqualTo(code);
        assertThat(stockOf(productId)).isEqualTo(99);

        Integer redemptions = jdbc.queryForObject(
                "SELECT COUNT(*) FROM promotion_redemptions WHERE order_id = ?",
                Integer.class, orderId);
        assertThat(redemptions).isEqualTo(1);

        long secondProduct = createProduct(seller.accessToken(), unique("Coupon product 2"), 20.00);
        addToCart(buyer.accessToken(), secondProduct, 1);
        api(buyer.accessToken())
                .header("Idempotency-Key", unique("coupon-order-2"))
                .body(Map.of("promotionCode", code))
                .post("/order")
                .then().statusCode(400)
                .body("error", equalTo("promotion_per_user_limit_reached"));
        assertThat(stockOf(secondProduct)).isEqualTo(100);
    }

    @Test
    void aMinimumAmountAndAnInactiveCodeAreRejectedBeforeCreatingTheOrder() {
        Account admin = newAdminAccount();
        String minimumCode = unique("MIN").toUpperCase();
        createPromotion(admin, minimumCode, "FIXED", 3.00, 100.00, true);

        Account seller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        long productId = createProduct(seller.accessToken(), unique("Cheap product"), 5.00);
        addToCart(buyer.accessToken(), productId, 1);

        api(buyer.accessToken())
                .body(Map.of("code", minimumCode))
                .post("/promotions/quote")
                .then().statusCode(400)
                .body("error", equalTo("promotion_minimum_not_met"));

        api(buyer.accessToken())
                .header("Idempotency-Key", unique("minimum-order"))
                .body(Map.of("promotionCode", minimumCode))
                .post("/order")
                .then().statusCode(400)
                .body("error", equalTo("promotion_minimum_not_met"));
        assertThat(stockOf(productId)).isEqualTo(100);

        String inactiveCode = unique("OFF").toUpperCase();
        createPromotion(admin, inactiveCode, "FIXED", 1.00, 0.00, false);
        api(buyer.accessToken())
                .body(Map.of("code", inactiveCode))
                .post("/promotions/quote")
                .then().statusCode(400)
                .body("error", equalTo("promotion_inactive"));
    }

    private Account newAdminAccount() {
        Account account = newAccount("USER");
        Long userId = jdbc.queryForObject(
                "SELECT id FROM users WHERE username = ?", Long.class, account.username());
        jdbc.update("DELETE FROM user_roles WHERE user_id = ?", userId);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) "
                + "SELECT ?, id FROM roles WHERE name = 'ADMIN'", userId);
        return new Account(account.username(), login(account.username(), PASSWORD));
    }

    private void createPromotion(Account admin, String code, String type, double value,
                                 double minimum, boolean active) {
        Map<String, Object> promotion = new HashMap<>();
        promotion.put("code", code);
        promotion.put("type", type);
        promotion.put("value", value);
        promotion.put("minimumOrderAmount", minimum);
        promotion.put("active", active);
        given().contentType("application/json").accept("application/json")
                .header("Authorization", "Bearer " + admin.accessToken())
                .body(promotion)
                .post("/admin/promotions")
                .then().statusCode(201);
    }
}
