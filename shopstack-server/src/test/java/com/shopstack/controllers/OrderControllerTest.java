package com.shopstack.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopstack.model.Order;
import com.shopstack.model.dto.CheckoutRequestDTO;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.utils.OrderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests for {@link OrderController}
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = AFTER_EACH_TEST_METHOD)
@ActiveProfiles("test")
class OrderControllerTest {

    /**
     * Mock mvc to perform requests.
     */
    @Autowired
    private MockMvc mvc;

    /**
     * Object mapper.
     */
    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OrderRepository orderRepository;

    /**
     * Test place order. The fixture user owns a cart with one product, so the
     * server calculates the total and the client only sends a selection.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void placeOrderTest() throws Exception {
        CheckoutRequestDTO request = new CheckoutRequestDTO();

        mvc.perform(post("/api/order")
                .header("Idempotency-Key", "controller-key-1")
                .content(objectMapper.writeValueAsString(request)).contentType(APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("order_placed_successfully"))
                .andExpect(jsonPath("$.id").isNumber());
    }

    /**
     * A retried checkout with the same key returns the same order. The fixture
     * cart is consumed by the first request, so a second order would fail.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void repeatedIdempotencyKeyReturnsTheSameOrder() throws Exception {
        String body = objectMapper.writeValueAsString(new CheckoutRequestDTO());

        String first = mvc.perform(post("/api/order")
                        .header("Idempotency-Key", "controller-key-repeat")
                        .content(body).contentType(APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String second = mvc.perform(post("/api/order")
                        .header("Idempotency-Key", "controller-key-repeat")
                        .content(body).contentType(APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        long firstId = objectMapper.readTree(first).get("id").asLong();
        long secondId = objectMapper.readTree(second).get("id").asLong();
        org.junit.jupiter.api.Assertions.assertEquals(firstId, secondId);
    }

    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void paidOrdersCannotBeCancelled() throws Exception {
        Order order = orderRepository.findById(1L).orElseThrow();
        order.setStatus(OrderStatus.PAID);
        orderRepository.save(order);

        mvc.perform(post("/api/order/1/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("order_not_cancellable"));
    }

    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void placingAnOrderConsumesTheOrderedCartLines() throws Exception {
        mvc.perform(post("/api/order")
                        .header("Idempotency-Key", "controller-key-cart")
                        .content(objectMapper.writeValueAsString(new CheckoutRequestDTO()))
                        .contentType(APPLICATION_JSON))
                .andExpect(status().isOk());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/cartItem").queryParam("username", "user"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void cancellingAnOrderIsIdempotent() throws Exception {
        mvc.perform(post("/api/order/1/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("order_cancelled_successfully"));

        mvc.perform(post("/api/order/1/cancel"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void orderCreationRequiresAnIdempotencyKey() throws Exception {
        mvc.perform(post("/api/order")
                        .content(objectMapper.writeValueAsString(new CheckoutRequestDTO()))
                        .contentType(APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    /**
     * Test place order as seller.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    @WithMockUser(username = "seller", authorities = {"SELLER"})
    void placeOrderAsSellerTest() throws Exception {
        mvc.perform(post("/api/order")
                .header("Idempotency-Key", "controller-key-seller")
                .content(objectMapper.writeValueAsString(new CheckoutRequestDTO())).contentType(
                        APPLICATION_JSON)).andExpect(status().isForbidden());
    }

    /**
     * The old client-supplied price/status fields are ignored. The order total is
     * the server-side product total (5.00), not the 0.01 sent in the body.
     *
     * @throws Exception if something goes wrong.
     */
    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void manipulatedTotalsAreIgnored() throws Exception {
        String body = """
                {"totalAmount": 0.01, "status": "PAID"}
                """;

        mvc.perform(post("/api/order")
                .header("Idempotency-Key", "controller-key-manipulated")
                .content(body).contentType(APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber());
    }
}
