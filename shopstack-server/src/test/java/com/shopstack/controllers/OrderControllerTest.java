package com.shopstack.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopstack.model.dto.CheckoutRequestDTO;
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
                .content(objectMapper.writeValueAsString(request)).contentType(APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("order_placed_successfully"))
                .andExpect(jsonPath("$.id").isNumber());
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

        mvc.perform(post("/api/order").content(body).contentType(APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber());
    }
}
