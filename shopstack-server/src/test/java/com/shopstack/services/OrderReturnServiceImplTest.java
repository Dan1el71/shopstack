package com.shopstack.services;

import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.kafka.ReturnEventProducer;
import com.shopstack.model.Order;
import com.shopstack.model.OrderItem;
import com.shopstack.model.OrderReturn;
import com.shopstack.model.Product;
import com.shopstack.model.Role;
import com.shopstack.model.User;
import com.shopstack.model.dto.CreateReturnRequestDTO;
import com.shopstack.model.dto.OrderReturnDTO;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.OrderReturnItemRepository;
import com.shopstack.repositories.OrderReturnRepository;
import com.shopstack.repositories.ProductRepository;
import com.shopstack.services.interfaces.UserService;
import com.shopstack.utils.OrderStatus;
import com.shopstack.utils.ReturnStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Return creation, seller authorization, stock restoration and refund enqueue.
 */
@ExtendWith(MockitoExtension.class)
class OrderReturnServiceImplTest {

    @Mock
    private OrderReturnRepository returnRepository;

    @Mock
    private OrderReturnItemRepository returnItemRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserService userService;

    @Mock
    private ReturnStockService returnStockService;

    @Mock
    private ReturnEventProducer returnEventProducer;

    private OrderReturnServiceImpl service;
    private User buyer;
    private User seller;
    private Order order;
    private OrderItem orderItem;
    private Product product;

    @BeforeEach
    void setUp() {
        service = new OrderReturnServiceImpl(returnRepository, returnItemRepository,
                orderRepository, productRepository, userService, returnStockService,
                returnEventProducer);
        SecurityContextHolder.clearContext();

        buyer = new User();
        buyer.setId(1L);
        buyer.setUsername("buyer");
        buyer.setEmail("buyer@example.com");

        seller = new User();
        seller.setId(2L);
        seller.setUsername("seller");

        product = new Product();
        product.setId(5L);
        product.setName("Phone");
        product.setUser(seller);

        orderItem = new OrderItem();
        orderItem.setId(10L);
        orderItem.setProductId(5L);
        orderItem.setProductName("Phone");
        orderItem.setUnitPrice(new BigDecimal("10.00"));
        orderItem.setQuantity(2);
        orderItem.setLineSubtotal(new BigDecimal("20.00"));
        orderItem.setLineTotal(new BigDecimal("22.00"));

        order = new Order();
        order.setId(50L);
        order.setUser(buyer);
        order.setStatus(OrderStatus.PAID);
        order.setCurrency("EUR");
        order.addItem(orderItem);

        lenient().when(userService.getByUsername("buyer")).thenReturn(buyer);
        lenient().when(userService.getByUsername("seller")).thenReturn(seller);
        lenient().when(returnRepository.save(org.mockito.ArgumentMatchers.any(OrderReturn.class)))
                .thenAnswer(invocation -> {
                    OrderReturn value = invocation.getArgument(0);
                    value.setId(77L);
                    return value;
                });
    }

    @Test
    void createsAPartialReturnAndProratesTheLineTotal() {
        authenticate("buyer", "USER");

        CreateReturnRequestDTO request = request(1);
        when(orderRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(order));
        when(returnItemRepository.sumCommittedQuantity(eq(50L), eq(10L),
                org.mockito.ArgumentMatchers.anyCollection())).thenReturn(0L);

        OrderReturnDTO result = service.createReturn(request);

        assertEquals(ReturnStatus.REQUESTED, result.getStatus());
        assertEquals(new BigDecimal("11.00"), result.getRefundAmount());
        assertEquals(1, result.getItems().size());
        assertEquals(new BigDecimal("11.00"), result.getItems().get(0).getRefundAmount());
    }

    @Test
    void rejectsReturningMoreUnitsThanWereBought() {
        authenticate("buyer", "USER");
        when(orderRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(order));
        when(returnItemRepository.sumCommittedQuantity(eq(50L), eq(10L),
                org.mockito.ArgumentMatchers.anyCollection())).thenReturn(1L);

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> service.createReturn(request(2)));

        assertEquals("return_quantity_exceeded", exception.getMessage());
    }

    @Test
    void rejectsUnpaidOrders() {
        authenticate("buyer", "USER");
        order.setStatus(OrderStatus.PAYMENT_PENDING);
        when(orderRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(order));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.createReturn(request(1)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals("order_not_returnable", exception.getReason());
    }

    @Test
    void ownerCannotApprove() {
        authenticate("buyer", "USER");
        OrderReturn orderReturn = pendingReturn();
        when(returnRepository.findByIdForUpdate(77L)).thenReturn(Optional.of(orderReturn));

        assertThrows(AccessDeniedException.class, () -> service.approve(77L));
        verify(returnStockService, never()).restore(orderReturn);
    }

    @Test
    void sellerApprovalRestoresStockAndEnqueuesTheRefund() {
        authenticate("seller", "SELLER");
        OrderReturn orderReturn = pendingReturn();
        when(returnRepository.findByIdForUpdate(77L)).thenReturn(Optional.of(orderReturn));
        when(productRepository.findAllById(List.of(5L))).thenReturn(List.of(product));

        OrderReturnDTO result = service.approve(77L);

        assertEquals(ReturnStatus.APPROVED, result.getStatus());
        verify(returnStockService).restore(orderReturn);
        verify(returnEventProducer).sendRefundRequested(orderReturn);
    }

    @Test
    void sellerCannotApproveAProductTheyDoNotOwn() {
        authenticate("seller", "SELLER");
        OrderReturn orderReturn = pendingReturn();
        User otherSeller = new User();
        otherSeller.setId(9L);
        product.setUser(otherSeller);
        when(returnRepository.findByIdForUpdate(77L)).thenReturn(Optional.of(orderReturn));
        when(productRepository.findAllById(List.of(5L))).thenReturn(List.of(product));

        assertThrows(AccessDeniedException.class, () -> service.approve(77L));
        verify(returnStockService, never()).restore(orderReturn);
    }

    @Test
    void rejectionDoesNotRestoreStock() {
        authenticate("seller", "SELLER");
        OrderReturn orderReturn = pendingReturn();
        when(returnRepository.findByIdForUpdate(77L)).thenReturn(Optional.of(orderReturn));
        when(productRepository.findAllById(List.of(5L))).thenReturn(List.of(product));

        OrderReturnDTO result = service.reject(77L);

        assertEquals(ReturnStatus.REJECTED, result.getStatus());
        verify(returnStockService, never()).restore(orderReturn);
        verify(returnEventProducer, never()).sendRefundRequested(orderReturn);
    }

    @Test
    void refundResultMovesAnApprovedReturnToRefunded() {
        OrderReturn orderReturn = pendingReturn();
        orderReturn.transitionTo(ReturnStatus.APPROVED);
        when(returnRepository.findByIdForUpdate(77L)).thenReturn(Optional.of(orderReturn));

        service.applyRefundResult(77L, true, null);

        assertEquals(ReturnStatus.REFUNDED, orderReturn.getStatus());
        verify(returnRepository).save(orderReturn);
    }

    @Test
    void failedRefundKeepsTheReturnApprovedAndRecordsTheError() {
        OrderReturn orderReturn = pendingReturn();
        orderReturn.transitionTo(ReturnStatus.APPROVED);
        when(returnRepository.findByIdForUpdate(77L)).thenReturn(Optional.of(orderReturn));

        service.applyRefundResult(77L, false, "card_refund_failed");

        assertEquals(ReturnStatus.APPROVED, orderReturn.getStatus());
        assertEquals("card_refund_failed", orderReturn.getRefundError());
    }

    @Test
    void customerListsOnlyTheirOwnReturns() {
        authenticate("buyer", "USER");
        Page<OrderReturn> page = new PageImpl<>(List.of(pendingReturn()),
                PageRequest.of(0, 10), 1);
        when(returnRepository.findByRequestedByIdOrderByCreatedAtDesc(eq(1L),
                org.mockito.ArgumentMatchers.any(Pageable.class))).thenReturn(page);

        var result = service.getMyReturns(0, 10);

        assertEquals(1, result.getTotalItems());
        assertEquals(ReturnStatus.REQUESTED, result.getData().get(0).getStatus());
    }

    @Test
    void adminListsEveryReturn() {
        authenticate("admin", "ADMIN");
        Page<OrderReturn> page = new PageImpl<>(List.of(pendingReturn()),
                PageRequest.of(0, 10), 1);
        when(returnRepository.findAll(org.mockito.ArgumentMatchers.any(Pageable.class))).thenReturn(page);

        var result = service.getAllReturns(0, 10);

        assertEquals(1, result.getTotalItems());
    }

    @Test
    void sellerListsReturnsForTheirProducts() {
        authenticate("seller", "SELLER");
        Page<OrderReturn> page = new PageImpl<>(List.of(pendingReturn()),
                PageRequest.of(0, 10), 1);
        when(returnRepository.findForSeller(eq(2L),
                org.mockito.ArgumentMatchers.any(Pageable.class))).thenReturn(page);

        var result = service.getSellerReturns(0, 10);

        assertEquals(1, result.getTotalItems());
    }

    @Test
    void sellerCannotReadAReturnThatContainsAnotherSellersProduct() {
        authenticate("seller", "SELLER");
        OrderReturn orderReturn = mixedReturn();
        Product otherProduct = new Product();
        otherProduct.setId(6L);
        User otherSeller = new User();
        otherSeller.setId(9L);
        otherProduct.setUser(otherSeller);

        when(returnRepository.findById(77L)).thenReturn(Optional.of(orderReturn));
        when(productRepository.findAllById(List.of(5L, 6L)))
                .thenReturn(List.of(product, otherProduct));

        assertThrows(AccessDeniedException.class, () -> service.getReturn(77L));
    }

    @Test
    void sellerCanReadAReturnWhenEveryProductIsTheirs() {
        authenticate("seller", "SELLER");
        OrderReturn orderReturn = pendingReturn();
        when(returnRepository.findById(77L)).thenReturn(Optional.of(orderReturn));
        when(productRepository.findAllById(List.of(5L))).thenReturn(List.of(product));

        assertEquals(77L, service.getReturn(77L).getReturnId());
    }

    @Test
    void buyerCanReadTheirOwnReturnButAnotherBuyerCannot() {
        authenticate("buyer", "USER");
        OrderReturn orderReturn = pendingReturn();
        when(returnRepository.findById(77L)).thenReturn(Optional.of(orderReturn));

        assertEquals(77L, service.getReturn(77L).getReturnId());

        User intruder = new User();
        intruder.setId(3L);
        intruder.setUsername("intruder");
        lenient().when(userService.getByUsername("intruder")).thenReturn(intruder);
        authenticate("intruder", "USER");

        assertThrows(AccessDeniedException.class, () -> service.getReturn(77L));
    }

    private OrderReturn mixedReturn() {
        OrderReturn orderReturn = pendingReturn();
        com.shopstack.model.OrderReturnItem other = new com.shopstack.model.OrderReturnItem();
        other.setOrderItemId(11L);
        other.setProductId(6L);
        other.setQuantity(1);
        other.setRefundAmount(new BigDecimal("10.00"));
        orderReturn.addItem(other);
        return orderReturn;
    }

    private CreateReturnRequestDTO request(int quantity) {
        CreateReturnRequestDTO request = new CreateReturnRequestDTO();
        request.setOrderId(50L);
        request.setReason("Damaged on arrival");
        CreateReturnRequestDTO.Item item = new CreateReturnRequestDTO.Item();
        item.setOrderItemId(10L);
        item.setQuantity(quantity);
        request.setItems(List.of(item));
        return request;
    }

    private OrderReturn pendingReturn() {
        OrderReturn orderReturn = new OrderReturn();
        orderReturn.setId(77L);
        orderReturn.setOrder(order);
        orderReturn.setRequestedBy(buyer);
        orderReturn.setStatus(ReturnStatus.REQUESTED);
        orderReturn.setReason("Damaged");
        orderReturn.setCurrency("EUR");
        orderReturn.setRefundAmount(new BigDecimal("22.00"));
        com.shopstack.model.OrderReturnItem item = new com.shopstack.model.OrderReturnItem();
        item.setOrderItemId(10L);
        item.setProductId(5L);
        item.setQuantity(2);
        item.setRefundAmount(new BigDecimal("22.00"));
        orderReturn.addItem(item);
        return orderReturn;
    }

    private void authenticate(String username, String authority) {
        org.springframework.security.core.userdetails.User principal =
                new org.springframework.security.core.userdetails.User(
                        username, "password", List.of(new SimpleGrantedAuthority(authority)));
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
