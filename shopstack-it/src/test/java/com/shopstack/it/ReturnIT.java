package com.shopstack.it;

import com.shopstack.utils.PaymentStatus;
import io.restassured.path.json.JsonPath;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;

/**
 * Black-box return flow: customer request, seller approval, stock restoration,
 * refund outbox event and the final REFUNDED state after the payment service
 * reports the Stripe result.
 */
class ReturnIT extends AbstractIT {

    @Test
    void approvingAReturnRestoresStockAndCompletesAfterTheRefund() {
        Account seller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        long productId = createProduct(seller.accessToken(), unique("Return product"), 25.00);
        addToCart(buyer.accessToken(), productId, 2);

        long orderId = api(buyer.accessToken())
                .header("Idempotency-Key", unique("return-order"))
                .body(Map.of())
                .post("/order")
                .then().statusCode(200)
                .extract().jsonPath().getLong("id");
        markOrderPaid(buyer, orderId);
        assertThat(stockOf(productId)).isEqualTo(98);

        long orderItemId = jdbc.queryForObject(
                "SELECT id FROM order_items WHERE order_id = ? AND product_id = ?",
                Long.class, orderId, productId);

        long returnId = api(buyer.accessToken())
                .body(returnRequest(orderId, orderItemId, 2, "Damaged on arrival"))
                .post("/returns")
                .then()
                .statusCode(201)
                .body("status", equalTo("REQUESTED"))
                .extract().jsonPath().getLong("returnId");

        api(seller.accessToken())
                .post("/returns/{id}/approve", returnId)
                .then()
                .statusCode(200)
                .body("status", equalTo("APPROVED"));

        assertThat(stockOf(productId)).isEqualTo(100);
        await().atMost(Duration.ofSeconds(45)).untilAsserted(() ->
                assertThat(outboxPublishedCount("refund.requested")).isGreaterThanOrEqualTo(1));

        publishRefundResult(UUID.randomUUID().toString(), returnId, orderId,
                PaymentStatus.SUCCEEDED, null);

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            JsonPath mine = api(buyer.accessToken()).get("/returns/my")
                    .then().statusCode(200).extract().jsonPath();
            assertThat(mine.getList("data.status", String.class)).contains("REFUNDED");
        });
    }

    @Test
    void rejectingAReturnDoesNotRestoreStock() {
        Account seller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        long productId = createProduct(seller.accessToken(), unique("Rejected return"), 15.00);
        addToCart(buyer.accessToken(), productId, 1);

        long orderId = api(buyer.accessToken())
                .header("Idempotency-Key", unique("reject-order"))
                .body(Map.of())
                .post("/order")
                .then().statusCode(200)
                .extract().jsonPath().getLong("id");
        markOrderPaid(buyer, orderId);
        long orderItemId = jdbc.queryForObject(
                "SELECT id FROM order_items WHERE order_id = ? AND product_id = ?",
                Long.class, orderId, productId);

        long returnId = api(buyer.accessToken())
                .body(returnRequest(orderId, orderItemId, 1, "Changed my mind"))
                .post("/returns")
                .then().statusCode(201)
                .extract().jsonPath().getLong("returnId");

        api(seller.accessToken())
                .post("/returns/{id}/reject", returnId)
                .then()
                .statusCode(200)
                .body("status", equalTo("REJECTED"));

        assertThat(stockOf(productId)).isEqualTo(99);
    }

    @Test
    void onlyTheSellerOfTheReturnedProductCanDecide() {
        Account seller = newAccount("SELLER");
        Account otherSeller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        long productId = createProduct(seller.accessToken(), unique("Owned return"), 10.00);
        addToCart(buyer.accessToken(), productId, 1);

        long orderId = api(buyer.accessToken())
                .header("Idempotency-Key", unique("owned-order"))
                .body(Map.of())
                .post("/order")
                .then().statusCode(200)
                .extract().jsonPath().getLong("id");
        markOrderPaid(buyer, orderId);
        long orderItemId = jdbc.queryForObject(
                "SELECT id FROM order_items WHERE order_id = ? AND product_id = ?",
                Long.class, orderId, productId);

        long returnId = api(buyer.accessToken())
                .body(returnRequest(orderId, orderItemId, 1, "Wrong size"))
                .post("/returns")
                .then().statusCode(201)
                .extract().jsonPath().getLong("returnId");

        api(otherSeller.accessToken())
                .post("/returns/{id}/approve", returnId)
                .then()
                .statusCode(403);
        api(buyer.accessToken())
                .post("/returns/{id}/approve", returnId)
                .then()
                .statusCode(403);
    }

    @Test
    void aMixedReturnIsNotVisibleToEitherSeller() {
        Account firstSeller = newAccount("SELLER");
        Account secondSeller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        long firstProduct = createProduct(firstSeller.accessToken(), unique("Mixed return A"), 10.00);
        long secondProduct = createProduct(secondSeller.accessToken(), unique("Mixed return B"), 20.00);
        addToCart(buyer.accessToken(), firstProduct, 1);
        addToCart(buyer.accessToken(), secondProduct, 1);

        long orderId = api(buyer.accessToken())
                .header("Idempotency-Key", unique("mixed-return-order"))
                .body(Map.of())
                .post("/order")
                .then().statusCode(200)
                .extract().jsonPath().getLong("id");
        markOrderPaid(buyer, orderId);

        long firstItem = jdbc.queryForObject(
                "SELECT id FROM order_items WHERE order_id = ? AND product_id = ?",
                Long.class, orderId, firstProduct);
        long secondItem = jdbc.queryForObject(
                "SELECT id FROM order_items WHERE order_id = ? AND product_id = ?",
                Long.class, orderId, secondProduct);

        Map<String, Object> request = new HashMap<>();
        request.put("orderId", orderId);
        request.put("reason", "Both items damaged");
        request.put("items", java.util.List.of(
                Map.of("orderItemId", firstItem, "quantity", 1),
                Map.of("orderItemId", secondItem, "quantity", 1)));

        long returnId = api(buyer.accessToken())
                .body(request)
                .post("/returns")
                .then().statusCode(201)
                .extract().jsonPath().getLong("returnId");

        api(buyer.accessToken()).get("/returns/{id}", returnId).then().statusCode(200);
        api(firstSeller.accessToken()).get("/returns/{id}", returnId).then().statusCode(403);
        api(secondSeller.accessToken()).get("/returns/{id}", returnId).then().statusCode(403);
        api(firstSeller.accessToken()).get("/returns/seller")
                .then().statusCode(200).body("totalItems", equalTo(0));
        api(secondSeller.accessToken()).get("/returns/seller")
                .then().statusCode(200).body("totalItems", equalTo(0));
    }

    private void markOrderPaid(Account buyer, long orderId) {
        String idempotencyKey = unique("return-pay");
        pay(buyer.accessToken(), orderId, idempotencyKey, "tok_visa_integration")
                .then().statusCode(200);
        long paymentId = paymentIdFor(buyer.accessToken(), orderId);
        publishPaymentResult(UUID.randomUUID().toString(), orderId, paymentId,
                PaymentStatus.SUCCEEDED, null);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(orderById(buyer.accessToken(), orderId).get("orderStatus"))
                        .isEqualTo("PAID"));
    }

    private Map<String, Object> returnRequest(long orderId, long orderItemId,
                                              int quantity, String reason) {
        Map<String, Object> body = new HashMap<>();
        body.put("orderId", orderId);
        body.put("reason", reason);
        body.put("items", java.util.List.of(Map.of(
                "orderItemId", orderItemId,
                "quantity", quantity)));
        return body;
    }
}
