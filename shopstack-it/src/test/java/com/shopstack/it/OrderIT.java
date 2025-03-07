package com.shopstack.it;

import io.restassured.path.json.JsonPath;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.equalTo;

/**
 * Order creation and the per-user order history, including the payment fields that are
 * null until a payment is requested.
 */
class OrderIT extends AbstractIT {

    @Test
    void placingAnOrderPersistsItForTheCurrentUser() {
        Account buyer = newAccount("USER");

        long orderId = placeOrder(buyer.accessToken(), "49.99");

        JsonPath orders = myOrders(buyer.accessToken());
        assertThat(orders.getLong("totalItems")).isEqualTo(1);

        Map<String, Object> order = orderById(buyer.accessToken(), orderId);
        assertThat(((Number) order.get("totalAmount")).doubleValue()).isCloseTo(49.99, within(0.001));
        assertThat(order.get("orderStatus")).isEqualTo("CREATED");
        assertThat(order.get("paymentId")).isNull();
        assertThat(order.get("paymentStatus")).isNull();
    }

    @Test
    void ordersAreScopedToTheAuthenticatedUser() {
        Account buyer = newAccount("USER");
        Account otherBuyer = newAccount("USER");

        long firstOrder = placeOrder(buyer.accessToken(), "10.00");
        long secondOrder = placeOrder(buyer.accessToken(), "20.00");

        JsonPath buyerOrders = myOrders(buyer.accessToken());
        assertThat(buyerOrders.getLong("totalItems")).isEqualTo(2);
        assertThat(buyerOrders.getList("data.orderId", Long.class))
                .containsExactlyInAnyOrder(firstOrder, secondOrder);

        JsonPath otherOrders = myOrders(otherBuyer.accessToken());
        assertThat(otherOrders.getLong("totalItems")).isZero();
        assertThat(otherOrders.getList("data")).isEmpty();
    }

    @Test
    void duplicatedCheckoutLinesCannotExceedThePersistedCartQuantity() {
        Account seller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        long productId = createProduct(seller.accessToken(), unique("Duplicate selection"), 12.00);
        addToCart(buyer.accessToken(), productId, 2);

        api(buyer.accessToken())
                .header("Idempotency-Key", unique("duplicate-selection"))
                .body(Map.of("items", List.of(
                        Map.of("productId", productId, "quantity", 2),
                        Map.of("productId", productId, "quantity", 2))))
                .post("/order")
                .then()
                .statusCode(400)
                .body("error", equalTo("cart_mismatch"));

        assertThat(stockOf(productId)).isEqualTo(100);
        assertThat(myOrders(buyer.accessToken()).getLong("totalItems")).isZero();
    }

    @Test
    void placingAnOrderWithAnEmptyCartIsRejected() {
        Account buyer = newAccount("USER");

        api(buyer.accessToken())
                .header("Idempotency-Key", unique("empty-cart"))
                .body(Map.of())
                .post("/order")
                .then()
                .statusCode(400)
                .body("error", equalTo("cart_empty"));
    }

    @Test
    void clientSuppliedAmountAndStatusAreIgnored() {
        Account seller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        String name = unique("Manipulated total");
        long productId = createProduct(seller.accessToken(), name, 42.00);
        addToCart(buyer.accessToken(), productId, 1);

        long orderId = api(buyer.accessToken())
                .header("Idempotency-Key", unique("manipulated"))
                .body(Map.of("totalAmount", 0.01, "status", "PAID"))
                .post("/order")
                .then()
                .statusCode(200)
                .extract().jsonPath().getLong("id");

        Map<String, Object> order = orderById(buyer.accessToken(), orderId);
        assertThat(((Number) order.get("totalAmount")).doubleValue()).isCloseTo(42.00, within(0.001));
        assertThat(order.get("orderStatus")).isEqualTo("CREATED");
        assertThat(order.get("currency")).isEqualTo("EUR");
    }

    @Test
    void placingAnOrderRequiresAuthentication() {
        api()
                .header("Idempotency-Key", unique("anonymous"))
                .body(Map.of("totalAmount", 12.34, "status", "CREATED"))
                .post("/order")
                .then()
                .statusCode(401);
    }

    @Test
    void retryingCheckoutWithTheSameKeyDoesNotCreateASecondOrder() {
        Account seller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        long productId = createProduct(seller.accessToken(), unique("Idempotent order"), 15.00);
        addToCart(buyer.accessToken(), productId, 1);
        String key = unique("order-key");

        long first = api(buyer.accessToken())
                .header("Idempotency-Key", key)
                .body(Map.of())
                .post("/order")
                .then().statusCode(200)
                .extract().jsonPath().getLong("id");

        long second = api(buyer.accessToken())
                .header("Idempotency-Key", key)
                .body(Map.of())
                .post("/order")
                .then().statusCode(200)
                .extract().jsonPath().getLong("id");

        assertThat(second).isEqualTo(first);
        assertThat(myOrders(buyer.accessToken()).getLong("totalItems")).isEqualTo(1);
        assertThat(stockOf(productId)).isEqualTo(99);
    }

    @Test
    void cancellingAnUnpaidOrderRestoresItsStock() {
        Account seller = newAccount("SELLER");
        Account buyer = newAccount("USER");
        long productId = createProduct(seller.accessToken(), unique("Cancelable order"), 11.00);
        addToCart(buyer.accessToken(), productId, 1);

        long orderId = api(buyer.accessToken())
                .header("Idempotency-Key", unique("order-cancel"))
                .body(Map.of())
                .post("/order")
                .then().statusCode(200)
                .extract().jsonPath().getLong("id");
        assertThat(stockOf(productId)).isEqualTo(99);

        api(buyer.accessToken())
                .post("/order/{id}/cancel", orderId)
                .then().statusCode(200)
                .body("message", equalTo("order_cancelled_successfully"));

        assertThat(stockOf(productId)).isEqualTo(100);
        assertThat(orderById(buyer.accessToken(), orderId).get("orderStatus")).isEqualTo("CANCELLED");

        // Cancelling again is idempotent and must not return the units twice.
        api(buyer.accessToken())
                .post("/order/{id}/cancel", orderId)
                .then().statusCode(200);
        assertThat(stockOf(productId)).isEqualTo(100);
    }

    @Test
    void orderListingIsPaginated() {
        Account buyer = newAccount("USER");
        long olderOrder = placeOrder(buyer.accessToken(), "5.00");
        long newerOrder = placeOrder(buyer.accessToken(), "6.00");

        JsonPath page = api(buyer.accessToken())
                .queryParam("page", 0)
                .queryParam("size", 1)
                .get("/order/my-orders")
                .then()
                .statusCode(200)
                .body("totalItems", equalTo(2))
                .body("pageSize", equalTo(1))
                .body("totalPages", equalTo(2))
                .extract().jsonPath();

        assertThat(page.getList("data.orderId", Long.class)).hasSize(1);
        assertThat(page.getList("data.orderId", Long.class)).containsAnyOf(olderOrder, newerOrder);
    }
}
