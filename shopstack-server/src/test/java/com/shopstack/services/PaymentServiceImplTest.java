package com.shopstack.services;

import com.shopstack.kafka.PaymentEventProducer;
import com.shopstack.kafka.events.PaymentRequestedEvent;
import com.shopstack.model.Order;
import com.shopstack.model.Payment;
import com.shopstack.model.User;
import com.shopstack.model.dto.PaymentDTO;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PaymentRepository;
import com.shopstack.utils.PaymentStatus;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for PaymentServiceImpl.
 */
@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private PaymentEventProducer paymentEventProducer;

    @Mock
    private OrderStockService orderStockService;

    @Mock
    private SecurityContext securityContext;

    @Mock
    private Authentication authentication;

    @Mock
    private UserDetails userDetails;

    private PaymentServiceImpl paymentService;
    private User buyer;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentServiceImpl(paymentRepository, orderRepository, paymentEventProducer, orderStockService);
        buyer = new User();
        buyer.setId(1L);
        buyer.setUsername("buyer");

        SecurityContextHolder.setContext(securityContext);
        lenient().when(securityContext.getAuthentication()).thenReturn(authentication);
        lenient().when(authentication.getPrincipal()).thenReturn(userDetails);
        lenient().when(userDetails.getUsername()).thenReturn("buyer");
    }

    @Test
    void testPaySuccessfully() {
        Long orderId = 1L;
        BigDecimal totalAmount = BigDecimal.valueOf(99.99);
        String stripeToken = "tok_visa";

        Order order = new Order();
        order.setId(orderId);
        order.setUser(buyer);
        order.setStatus(com.shopstack.utils.OrderStatus.CREATED);
        order.setTotalAmount(totalAmount);

        Payment payment = new Payment();
        payment.setId(100L);
        payment.setOrder(order);
        payment.setAmount(totalAmount);
        payment.setStatus(PaymentStatus.PENDING);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenReturn(payment);

        PaymentDTO paymentDTO = new PaymentDTO();
        paymentDTO.setStripeToken(stripeToken);
        String idempotencyKey = "test-payment-key";

        paymentService.pay(orderId, paymentDTO, idempotencyKey);

        verify(paymentRepository).saveAndFlush(any(Payment.class));
        
        ArgumentCaptor<PaymentRequestedEvent> eventCaptor = ArgumentCaptor.forClass(PaymentRequestedEvent.class);
        verify(paymentEventProducer).sendPaymentRequested(eventCaptor.capture());

        PaymentRequestedEvent capturedEvent = eventCaptor.getValue();
        assertEquals(100L, capturedEvent.paymentId());
        assertEquals(orderId, capturedEvent.orderId());
        assertEquals(totalAmount, capturedEvent.amount());
        assertEquals("EUR", capturedEvent.currency());
        assertEquals(stripeToken, capturedEvent.stripeToken());
        assertEquals(idempotencyKey, capturedEvent.idempotencyKey());
    }

    @Test
    void testPayOrderNotFound() {
        Long orderId = 999L;
        PaymentDTO paymentDTO = new PaymentDTO();
        paymentDTO.setStripeToken("tok_visa");

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> {
            paymentService.pay(orderId, paymentDTO, "test-payment-key");
        });

        verify(paymentRepository, never()).save(any());
        verify(paymentEventProducer, never()).sendPaymentRequested(any());
    }

    @Test
    void testDuplicateIdempotencyKeyDoesNotCreateAnotherPayment() {
        Long orderId = 1L;
        String idempotencyKey = "test-payment-key";
        Order order = new Order();
        order.setId(orderId);
        order.setUser(buyer);
        Payment existingPayment = new Payment();
        existingPayment.setOrder(order);
        existingPayment.setStatus(PaymentStatus.PENDING);
        when(paymentRepository.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.of(existingPayment));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        paymentService.pay(orderId, new PaymentDTO(), idempotencyKey);

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
        verifyNoInteractions(paymentEventProducer);
    }

    @Test
    void reusingAFailedIdempotencyKeyReturnsAConflictAndDoesNotChargeAgain() {
        Long orderId = 4L;
        String idempotencyKey = "failed-payment-key";
        Order order = new Order();
        order.setId(orderId);
        order.setUser(buyer);
        Payment failedPayment = new Payment();
        failedPayment.setOrder(order);
        failedPayment.setStatus(PaymentStatus.FAILED);
        when(paymentRepository.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.of(failedPayment));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        var exception = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> paymentService.pay(orderId, new PaymentDTO(), idempotencyKey));

        assertEquals(org.springframework.http.HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals("payment_retry_requires_new_idempotency_key", exception.getReason());
        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
        verifyNoInteractions(paymentEventProducer);
    }

    @Test
    void reusingAnIdempotencyKeyForAnotherOrderConflicts() {
        Long firstOrderId = 5L;
        Long secondOrderId = 6L;
        String idempotencyKey = "shared-payment-key";
        Order firstOrder = new Order();
        firstOrder.setId(firstOrderId);
        firstOrder.setUser(buyer);
        Order secondOrder = new Order();
        secondOrder.setId(secondOrderId);
        secondOrder.setUser(buyer);

        Payment existingPayment = new Payment();
        existingPayment.setOrder(firstOrder);
        existingPayment.setStatus(PaymentStatus.PENDING);
        when(paymentRepository.findByIdempotencyKey(idempotencyKey)).thenReturn(Optional.of(existingPayment));
        when(orderRepository.findByIdForUpdate(secondOrderId)).thenReturn(Optional.of(secondOrder));

        var exception = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> paymentService.pay(secondOrderId, new PaymentDTO(), idempotencyKey));

        assertEquals(org.springframework.http.HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals("idempotency_key_reused", exception.getReason());
        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
        verifyNoInteractions(paymentEventProducer);
    }

    @Test
    void retryingAFailedPaymentReservesStockAgain() {
        Long orderId = 3L;
        Order order = new Order();
        order.setId(orderId);
        order.setUser(buyer);
        order.setStatus(com.shopstack.utils.OrderStatus.PAYMENT_FAILED);
        order.setTotalAmount(new BigDecimal("12.34"));
        order.setStockRestoredAt(java.time.LocalDateTime.now());

        Payment payment = new Payment();
        payment.setId(300L);
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setStatus(PaymentStatus.PENDING);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenReturn(payment);

        paymentService.pay(orderId, new PaymentDTO(), "retry-payment-key");

        verify(orderStockService).reserve(order);
        assertEquals(com.shopstack.utils.OrderStatus.PAYMENT_PENDING, order.getStatus());
        verify(paymentEventProducer).sendPaymentRequested(any());
    }

    @Test
        void testDifferentKeyDoesNotStartPaymentWhileOrderPaymentIsPending() {
        Long orderId = 1L;
        String idempotencyKey = "test-payment-key";
        Order order = new Order();
        order.setId(orderId);
        order.setUser(buyer);
        order.setTotalAmount(BigDecimal.TEN);
        Payment existingPayment = new Payment();
        existingPayment.setOrder(order);
        existingPayment.setStatus(PaymentStatus.PENDING);
        when(paymentRepository.findByIdempotencyKey(idempotencyKey))
            .thenReturn(Optional.empty());
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentRepository.findFirstByOrderIdOrderByIdDesc(orderId)).thenReturn(existingPayment);

        paymentService.pay(orderId, new PaymentDTO(), idempotencyKey);

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
        verify(paymentEventProducer, never()).sendPaymentRequested(any());
    }
}
