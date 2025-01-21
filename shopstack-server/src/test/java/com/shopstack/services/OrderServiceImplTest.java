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
import com.shopstack.repositories.CartRepository;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PaymentRepository;
import com.shopstack.repositories.ProductRepository;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
    private ProductRepository productRepository;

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
                cartRepository, productRepository, BigDecimal.ZERO);
        SecurityContextHolder.setContext(securityContext);

        user = new User();
        user.setId(1L);
        user.setUsername("testuser");

        product = new Product();
        product.setId(5L);
        product.setName("Phone");
        product.setPrice(10.00);
        product.setStock(10);

        cartItem = new CartItem();
        cartItem.setId(100L);
        cartItem.setProduct(product);
        cartItem.setName("stale name");
        cartItem.setPrice(0.01);
        cartItem.setQuantity(2);

        cart = new Cart();
        cart.setId(50L);
        cart.getItems().add(cartItem);

        when(securityContext.getAuthentication()).thenReturn(authentication);
        when(authentication.getPrincipal()).thenReturn(userDetails);
        when(userDetails.getUsername()).thenReturn("testuser");
        when(userService.getByUsername("testuser")).thenReturn(user);
    }

    @Test
    void placesOrderFromCartAndRecalculatesTotals() {
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(10L);
            return order;
        });

        Long orderId = orderService.placeOrder(new CheckoutRequestDTO());

        assertEquals(10L, orderId);

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(orderCaptor.capture());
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
                cartRepository, productRepository, new BigDecimal("0.21"));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(11L);
            return order;
        });

        orderService.placeOrder(new CheckoutRequestDTO());

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(orderCaptor.capture());
        Order saved = orderCaptor.getValue();

        assertEquals(new BigDecimal("20.00"), saved.getSubtotalAmount());
        assertEquals(new BigDecimal("4.20"), saved.getTaxAmount());
        assertEquals(new BigDecimal("24.20"), saved.getTotalAmount());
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
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(12L);
            return order;
        });

        orderService.placeOrder(request);

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(orderCaptor.capture());
        // The stale cart price (0.01) and any client amount are ignored.
        assertEquals(new BigDecimal("20.00"), orderCaptor.getValue().getTotalAmount());
    }

    @Test
    void rejectsInsufficientStockAndDoesNotCreateOrder() {
        product.setStock(1);

        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));

        assertThrows(InsufficientStockException.class, () -> orderService.placeOrder(new CheckoutRequestDTO()));

        verify(orderRepository, never()).save(any(Order.class));
        verify(productRepository, never()).save(any(Product.class));
        assertEquals(1, product.getStock());
    }

    @Test
    void rejectsEmptyCart() {
        cart.getItems().clear();
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));

        assertThrows(InvalidInputException.class, () -> orderService.placeOrder(new CheckoutRequestDTO()));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void rejectsSelectionThatDoesNotMatchCart() {
        CheckoutRequestDTO request = new CheckoutRequestDTO();
        CheckoutRequestDTO.Item requested = new CheckoutRequestDTO.Item();
        requested.setProductId(5L);
        requested.setQuantity(99);
        request.getItems().add(requested);

        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));

        assertThrows(InvalidInputException.class, () -> orderService.placeOrder(request));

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
