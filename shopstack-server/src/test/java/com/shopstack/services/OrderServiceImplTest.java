package com.shopstack.services;

import com.shopstack.exceptions.InsufficientStockException;
import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.model.Cart;
import com.shopstack.model.CartItem;
import com.shopstack.model.Order;
import com.shopstack.model.OrderItem;
import com.shopstack.model.Payment;
import com.shopstack.model.Product;
import com.shopstack.model.User;
import com.shopstack.model.dto.CheckoutRequestDTO;
import com.shopstack.model.dto.OrderWithPaymentDTO;
import com.shopstack.model.dto.PaginatedDTO;
import com.shopstack.repositories.CartItemRepository;
import com.shopstack.repositories.CartRepository;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PaymentRepository;
import com.shopstack.repositories.ProductRepository;
import com.shopstack.services.interfaces.PromotionService;
import com.shopstack.services.interfaces.PromotionService.PromotionApplication;
import com.shopstack.services.interfaces.UserService;
import com.shopstack.utils.Currency;
import com.shopstack.utils.OrderStatus;
import com.shopstack.utils.PaymentStatus;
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
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for OrderServiceImpl. They cover the server-side checkout rules:
 * values come from the cart/products, never from the request.
 */
@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private UserService userService;

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private OrderStockService orderStockService;

    @Mock
    private PromotionService promotionService;

    @Mock
    private SecurityContext securityContext;

    @Mock
    private Authentication authentication;

    @Mock
    private UserDetails userDetails;

    private OrderServiceImpl orderService;
    private User user;
    private Cart cart;
    private Product product;
    private CartItem cartItem;

    @BeforeEach
    void setUp() {
        orderService = new OrderServiceImpl(orderRepository, paymentRepository, userService,
                cartRepository, cartItemRepository, productRepository, orderStockService, promotionService, BigDecimal.ZERO);
        SecurityContextHolder.setContext(securityContext);

        user = new User();
        user.setId(1L);
        user.setUsername("testuser");

        product = new Product();
        product.setId(5L);
        product.setName("Phone");
        product.setPrice(new BigDecimal("10.00"));
        product.setStock(10);

        cartItem = new CartItem();
        cartItem.setId(100L);
        cartItem.setProduct(product);
        cartItem.setName("stale name");
        cartItem.setPrice(new BigDecimal("0.01"));
        cartItem.setQuantity(2);

        cart = new Cart();
        cart.setId(50L);
        cart.getItems().add(cartItem);

        lenient().when(securityContext.getAuthentication()).thenReturn(authentication);
        lenient().when(authentication.getPrincipal()).thenReturn(userDetails);
        lenient().when(userDetails.getUsername()).thenReturn("testuser");
        lenient().when(userService.getByUsername("testuser")).thenReturn(user);
    }

    @Test
    void placesOrderFromCartAndRecalculatesTotals() {
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(10L);
            return order;
        });

        Long orderId = orderService.placeOrder(new CheckoutRequestDTO(), "order-key");

        assertEquals(10L, orderId);

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        Order saved = orderCaptor.getValue();

        assertEquals(OrderStatus.CREATED, saved.getStatus());
        assertEquals(Currency.EUR, saved.getCurrency());
        assertEquals(new BigDecimal("20.00"), saved.getSubtotalAmount());
        assertEquals(new BigDecimal("0.00"), saved.getTaxAmount());
        assertEquals(new BigDecimal("20.00"), saved.getTotalAmount());
        assertEquals(1, saved.getItems().size());

        OrderItem item = saved.getItems().get(0);
        assertEquals(5L, item.getProductId());
        assertEquals("Phone", item.getProductName());
        assertEquals(new BigDecimal("10.00"), item.getUnitPrice());
        assertEquals(2, item.getQuantity());
        assertEquals(new BigDecimal("20.00"), item.getLineSubtotal());
        assertEquals(new BigDecimal("20.00"), item.getLineTotal());
        assertEquals(Currency.EUR, item.getCurrency());

        assertEquals(8, product.getStock());
        verify(productRepository).save(product);
    }

    @Test
    void appliesConfiguredTaxRateWithBigDecimal() {
        orderService = new OrderServiceImpl(orderRepository, paymentRepository, userService,
                cartRepository, cartItemRepository, productRepository, orderStockService, promotionService, new BigDecimal("0.21"));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(11L);
            return order;
        });

        orderService.placeOrder(new CheckoutRequestDTO(), "order-key");

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        Order saved = orderCaptor.getValue();

        assertEquals(new BigDecimal("20.00"), saved.getSubtotalAmount());
        assertEquals(new BigDecimal("4.20"), saved.getTaxAmount());
        assertEquals(new BigDecimal("24.20"), saved.getTotalAmount());
    }

    @Test
    void keepsDecimalPrecisionInLineAndOrderTotals() {
        orderService = new OrderServiceImpl(orderRepository, paymentRepository, userService,
                cartRepository, cartItemRepository, productRepository, orderStockService, promotionService, new BigDecimal("0.21"));
        product.setPrice(new BigDecimal("19.99"));
        cartItem.setQuantity(3);

        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(13L);
            return order;
        });

        orderService.placeOrder(new CheckoutRequestDTO(), "decimal-key");

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        Order saved = orderCaptor.getValue();

        OrderItem item = saved.getItems().get(0);
        assertEquals(new BigDecimal("19.99"), item.getUnitPrice());
        assertEquals(new BigDecimal("59.97"), item.getLineSubtotal());
        assertEquals(new BigDecimal("12.59"), item.getTaxAmount());
        assertEquals(new BigDecimal("72.56"), item.getLineTotal());
        assertEquals(new BigDecimal("59.97"), saved.getSubtotalAmount());
        assertEquals(new BigDecimal("12.59"), saved.getTaxAmount());
        assertEquals(new BigDecimal("72.56"), saved.getTotalAmount());
    }

    @Test
    void retryWithSameIdempotencyKeyReturnsTheExistingOrderWithoutReservingStockAgain() {
        Order existing = new Order();
        existing.setId(99L);
        existing.setUser(user);
        existing.setIdempotencyKey("same-key");
        existing.setStatus(OrderStatus.CREATED);

        when(orderRepository.findByUserIdAndIdempotencyKey(1L, "same-key")).thenReturn(Optional.of(existing));

        Long orderId = orderService.placeOrder(new CheckoutRequestDTO(), "same-key");

        assertEquals(99L, orderId);
        verifyNoInteractions(cartRepository, productRepository);
        verify(orderRepository, never()).saveAndFlush(any(Order.class));
    }

    @Test
    void idempotencyLookupIsScopedToTheAuthenticatedUser() {
        when(orderRepository.findByUserIdAndIdempotencyKey(1L, "scoped-key"))
                .thenReturn(Optional.empty());
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(77L);
            return order;
        });

        Long orderId = orderService.placeOrder(new CheckoutRequestDTO(), "scoped-key");

        assertEquals(77L, orderId);
        verify(orderRepository).findByUserIdAndIdempotencyKey(1L, "scoped-key");
    }

    @Test
    void cancellingAnUnpaidOrderReleasesItsStockReservation() {
        Order order = new Order();
        order.setId(20L);
        order.setUser(user);
        order.setStatus(OrderStatus.PAYMENT_FAILED);
        when(orderRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(order));

        orderService.cancelOrder(20L);

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        verify(orderStockService).release(order);
        verify(orderRepository).save(order);
    }

    @Test
    void paidOrdersCannotBeCancelledWithoutARefund() {
        Order order = new Order();
        order.setId(21L);
        order.setUser(user);
        order.setStatus(OrderStatus.PAID);
        when(orderRepository.findByIdForUpdate(21L)).thenReturn(Optional.of(order));

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> orderService.cancelOrder(21L));

        verify(orderStockService, never()).release(any(Order.class));
    }

    @Test
    void ignoresClientSuppliedSelectionWhenCartIsUsed() {
        CheckoutRequestDTO request = new CheckoutRequestDTO();
        CheckoutRequestDTO.Item requested = new CheckoutRequestDTO.Item();
        requested.setProductId(5L);
        requested.setQuantity(2);
        request.getItems().add(requested);

        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(12L);
            return order;
        });

        orderService.placeOrder(request, "order-key");

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        // The stale cart price (0.01) and any client amount are ignored.
        assertEquals(new BigDecimal("20.00"), orderCaptor.getValue().getTotalAmount());
    }

    @Test
    void rejectsInsufficientStockAndDoesNotCreateOrder() {
        product.setStock(1);

        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));

        assertThrows(InsufficientStockException.class, () -> orderService.placeOrder(new CheckoutRequestDTO(), "order-key"));

        verify(orderRepository, never()).saveAndFlush(any(Order.class));
        verify(productRepository, never()).save(any(Product.class));
        assertEquals(1, product.getStock());
    }

    @Test
    void rejectsEmptyCart() {
        cart.getItems().clear();
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));

        assertThrows(InvalidInputException.class, () -> orderService.placeOrder(new CheckoutRequestDTO(), "order-key"));

        verify(orderRepository, never()).saveAndFlush(any(Order.class));
    }

    @Test
    void rejectsSelectionThatDoesNotMatchCart() {
        CheckoutRequestDTO request = new CheckoutRequestDTO();
        CheckoutRequestDTO.Item requested = new CheckoutRequestDTO.Item();
        requested.setProductId(5L);
        requested.setQuantity(99);
        request.getItems().add(requested);

        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));

        assertThrows(InvalidInputException.class, () -> orderService.placeOrder(request, "order-key"));

        verify(productRepository, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void rejectsDuplicateLinesWhoseSumExceedsThePersistedQuantity() {
        CheckoutRequestDTO request = new CheckoutRequestDTO();
        request.getItems().add(requestedItem(5L, 2));
        request.getItems().add(requestedItem(5L, 2));

        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> orderService.placeOrder(request, "duplicate-key"));

        assertEquals("cart_mismatch", exception.getMessage());
        verify(productRepository, never()).findByIdForUpdate(anyLong());
        verify(orderRepository, never()).saveAndFlush(any(Order.class));
        verify(cartItemRepository, never()).deleteOrderedLines(anyLong(), any());
        assertEquals(10, product.getStock());
    }

    @Test
    void aSplitSelectionWhoseSumMatchesTheCartIsOrderedOnce() {
        cartItem.setQuantity(4);
        CheckoutRequestDTO request = new CheckoutRequestDTO();
        request.getItems().add(requestedItem(5L, 3));
        request.getItems().add(requestedItem(5L, 1));

        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(14L);
            return order;
        });

        Long orderId = orderService.placeOrder(request, "split-key");

        assertEquals(14L, orderId);
        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        assertEquals(1, orderCaptor.getValue().getItems().size());
        assertEquals(4, orderCaptor.getValue().getItems().get(0).getQuantity());
        assertEquals(new BigDecimal("40.00"), orderCaptor.getValue().getTotalAmount());
        assertEquals(6, product.getStock());
    }

    private CheckoutRequestDTO.Item requestedItem(Long productId, int quantity) {
        CheckoutRequestDTO.Item item = new CheckoutRequestDTO.Item();
        item.setProductId(productId);
        item.setQuantity(quantity);
        return item;
    }

    @Test
    void appliesAPromotionFromTheServerAndRecordsTheRedemption() {
        CheckoutRequestDTO request = new CheckoutRequestDTO();
        request.setPromotionCode("save10");
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(promotionService.apply("save10", new BigDecimal("20.00"), 1L, true))
                .thenReturn(new PromotionApplication(9L, "SAVE10",
                        new BigDecimal("2.00"), new BigDecimal("18.00")));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(30L);
            return order;
        });

        Long orderId = orderService.placeOrder(request, "coupon-key");

        assertEquals(30L, orderId);
        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        Order saved = orderCaptor.getValue();
        assertEquals("SAVE10", saved.getPromotionCode());
        assertEquals(new BigDecimal("2.00"), saved.getDiscountAmount());
        assertEquals(new BigDecimal("18.00"), saved.getTotalAmount());
        assertEquals(new BigDecimal("18.00"), saved.getItems().get(0).getLineTotal());
        assertEquals(new BigDecimal("2.00"), saved.getItems().get(0).getDiscountAmount());
        verify(promotionService).recordRedemption(
                org.mockito.ArgumentMatchers.any(PromotionApplication.class), eq(30L), eq(1L));
    }

    @Test
    void aClientDiscountAmountCannotChangeTheOrderTotal() {
        CheckoutRequestDTO request = new CheckoutRequestDTO();
        request.setPromotionCode("SAVE10");
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(promotionService.apply("SAVE10", new BigDecimal("20.00"), 1L, true))
                .thenReturn(new PromotionApplication(9L, "SAVE10",
                        new BigDecimal("2.00"), new BigDecimal("18.00")));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(31L);
            return order;
        });

        orderService.placeOrder(request, "coupon-key-2");

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        assertEquals(new BigDecimal("18.00"), orderCaptor.getValue().getTotalAmount());
    }

    @Test
    void quotesAPromotionAgainstTheCurrentCartPrices() {
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findById(5L)).thenReturn(Optional.of(product));
        when(promotionService.apply("save10", new BigDecimal("20.00"), 1L, false))
                .thenReturn(new PromotionApplication(9L, "SAVE10",
                        new BigDecimal("2.00"), new BigDecimal("18.00")));

        com.shopstack.model.dto.PromotionQuoteDTO quote = orderService.quotePromotion("save10");

        assertEquals("SAVE10", quote.getCode());
        assertEquals(new BigDecimal("20.00"), quote.getSubtotalAmount());
        assertEquals(new BigDecimal("2.00"), quote.getDiscountAmount());
        assertEquals(new BigDecimal("18.00"), quote.getTotalAmount());
        assertEquals(Currency.EUR, quote.getCurrency());
        verify(productRepository, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void getUserOrdersReturnsCurrencyAndBreakdown() {
        Order order = new Order();
        order.setId(10L);
        order.setSubtotalAmount(new BigDecimal("99.99"));
        order.setTaxAmount(new BigDecimal("0.00"));
        order.setTotalAmount(new BigDecimal("99.99"));
        order.setCurrency(Currency.EUR);
        order.setStatus(OrderStatus.PAID);
        order.setCreatedAt(LocalDateTime.now());
        order.setUser(user);

        Pageable pageable = PageRequest.of(0, 10);
        Page<Order> orderPage = new PageImpl<>(List.of(order), pageable, 1);

        Payment payment = new Payment();
        payment.setId(100L);
        payment.setAmount(new BigDecimal("99.99"));
        payment.setCurrency(Currency.EUR);
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setCreatedAt(LocalDateTime.now());
        payment.setOrder(order);

        when(orderRepository.findByUserIdOrderByCreatedAtDesc(eq(1L), any(Pageable.class))).thenReturn(orderPage);
        when(paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(10L)).thenReturn(payment);

        PaginatedDTO<OrderWithPaymentDTO> result = orderService.getUserOrders(0, 10);

        assertNotNull(result);
        assertEquals(1, result.getData().size());
        OrderWithPaymentDTO dto = result.getData().get(0);
        assertEquals(10L, dto.getOrderId());
        assertEquals(Currency.EUR, dto.getCurrency());
        assertEquals(Currency.EUR, dto.getPaymentCurrency());
        assertEquals(PaymentStatus.SUCCEEDED, dto.getPaymentStatus());
    }

    @Test
    void getUserOrdersWithoutPaymentLeavesPaymentFieldsEmpty() {
        Order order = new Order();
        order.setId(10L);
        order.setTotalAmount(new BigDecimal("5.00"));
        order.setStatus(OrderStatus.CREATED);
        order.setCreatedAt(LocalDateTime.now());
        order.setUser(user);

        Pageable pageable = PageRequest.of(0, 10);
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(order), pageable, 1));
        when(paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(10L)).thenReturn(null);

        PaginatedDTO<OrderWithPaymentDTO> result = orderService.getUserOrders(0, 10);

        assertNull(result.getData().get(0).getPaymentId());
        assertNull(result.getData().get(0).getPaymentStatus());
    }
}
