package com.shopstack.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopstack.model.dto.CreateReturnRequestDTO;
import com.shopstack.model.dto.OrderReturnDTO;
import com.shopstack.services.interfaces.OrderReturnService;
import com.shopstack.utils.ReturnStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Endpoint contract and role gate for returns.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = AFTER_EACH_TEST_METHOD)
@ActiveProfiles("test")
class OrderReturnControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private OrderReturnService orderReturnService;

    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void customerCreatesAReturnRequest() throws Exception {
        when(orderReturnService.createReturn(any())).thenReturn(dto());

        mvc.perform(post("/api/returns")
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.returnId").value(42))
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.refundAmount").value(11.00));
    }

    @Test
    @WithMockUser(username = "seller", authorities = {"SELLER"})
    void sellersCannotOpenCustomerReturns() throws Exception {
        mvc.perform(post("/api/returns")
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request())))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void customerListsTheirReturns() throws Exception {
        when(orderReturnService.getMyReturns(0, 10)).thenReturn(
                com.shopstack.model.dto.PaginatedDTO.buildPaginatedResponse(
                        new org.springframework.data.domain.PageImpl<>(
                                List.of(dto()),
                                org.springframework.data.domain.PageRequest.of(0, 10),
                                1)));

        mvc.perform(get("/api/returns/my"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void customerReadsOneReturn() throws Exception {
        when(orderReturnService.getReturn(42L)).thenReturn(dto());

        mvc.perform(get("/api/returns/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.returnId").value(42));
    }

    @Test
    @WithMockUser(username = "seller", authorities = {"SELLER"})
    void sellerRejectsAReturn() throws Exception {
        OrderReturnDTO rejected = dto();
        rejected.setStatus(ReturnStatus.REJECTED);
        when(orderReturnService.reject(42L)).thenReturn(rejected);

        mvc.perform(post("/api/returns/42/reject"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    @WithMockUser(username = "admin", authorities = {"ADMIN"})
    void adminCanListEveryReturn() throws Exception {
        when(orderReturnService.getAllReturns(0, 10)).thenReturn(
                com.shopstack.model.dto.PaginatedDTO.buildPaginatedResponse(
                        new org.springframework.data.domain.PageImpl<>(
                                List.of(dto()),
                                org.springframework.data.domain.PageRequest.of(0, 10),
                                1)));

        mvc.perform(get("/api/returns/admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
    }

    private CreateReturnRequestDTO request() {
        CreateReturnRequestDTO request = new CreateReturnRequestDTO();
        request.setOrderId(50L);
        request.setReason("Damaged");
        CreateReturnRequestDTO.Item item = new CreateReturnRequestDTO.Item();
        item.setOrderItemId(10L);
        item.setQuantity(1);
        request.setItems(List.of(item));
        return request;
    }

    private OrderReturnDTO dto() {
        OrderReturnDTO dto = new OrderReturnDTO();
        dto.setReturnId(42L);
        dto.setOrderId(50L);
        dto.setStatus(ReturnStatus.REQUESTED);
        dto.setReason("Damaged");
        dto.setRefundAmount(new BigDecimal("11.00"));
        dto.setCurrency("EUR");
        return dto;
    }
}
