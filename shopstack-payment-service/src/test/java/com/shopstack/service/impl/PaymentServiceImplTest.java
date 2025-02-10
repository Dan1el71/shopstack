package com.shopstack.service.impl;

import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.StripeException;
import com.shopstack.kafka.PaymentResultProducer;
import com.shopstack.kafka.events.PaymentRequestedEvent;
import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.model.Payment;
import com.shopstack.model.stripe.StripePaymentResult;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.service.StripePaymentService;
import com.shopstack.utils.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for PaymentServiceImpl.
 */
@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {

    @Mock
    private StripePaymentService stripePaymentService;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentResultProducer resultProducer;

    @Mock
    private InboxEventRepository inboxEventRepository;

    private PaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentServiceImpl(
            stripePaymentService, paymentRepository, resultProducer, inboxEventRepository
        );
    }

    @Test
    void testProcessPaymentSuccess() throws StripeException {
        Long paymentId = 100L;
        Long orderId = 1L;
        BigDecimal amount = new BigDecimal("99.99");
        String stripeToken = "pm_1234567890";

        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-100", paymentId, orderId, amount, "EUR", stripeToken, paymentId.toString()
        );
        StripePaymentResult stripeResult = new StripePaymentResult("pi_success_123", "succeeded");

        when(stripePaymentService.charge(amount, "EUR", stripeToken, paymentId.toString(), paymentId, orderId))
                .thenReturn(stripeResult);

        paymentService.processPayment(event);

        verify(inboxEventRepository).saveAndFlush(any());
        verify(stripePaymentService).charge(amount, "EUR", stripeToken, paymentId.toString(), paymentId, orderId);
        verify(paymentRepository).save(any(Payment.class));
        verify(resultProducer).sendSucceeded(orderId, paymentId);
        verify(resultProducer, never()).sendFailed(anyLong(), anyLong(), anyString());

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());

        Payment savedPayment = paymentCaptor.getValue();
        assertEquals(paymentId, savedPayment.getPaymentId());
        assertEquals(orderId, savedPayment.getOrderId());
        assertEquals("pi_success_123", savedPayment.getStripePaymentId());
        assertEquals(amount, savedPayment.getAmount());
        assertEquals("EUR", savedPayment.getCurrency());
        assertEquals(PaymentStatus.SUCCEEDED, savedPayment.getStatus());
    }

    @Test
    void testRequiresActionIsPendingAndDoesNotPublishSuccess() throws StripeException {
        Long paymentId = 108L;
        Long orderId = 9L;
        BigDecimal amount = new BigDecimal("40.00");
        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-108", paymentId, orderId, amount, "EUR", "pm_action", paymentId.toString()
        );
        when(stripePaymentService.charge(amount, "EUR", "pm_action", paymentId.toString(), paymentId, orderId))
                .thenReturn(new StripePaymentResult("pi_action", "requires_action"));

        paymentService.processPayment(event);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertEquals(PaymentStatus.PENDING, paymentCaptor.getValue().getStatus());
        assertEquals("pi_action", paymentCaptor.getValue().getStripePaymentId());
        verify(resultProducer, never()).sendSucceeded(anyLong(), anyLong());
        verify(resultProducer, never()).sendFailed(anyLong(), anyLong(), anyString());
    }

    @Test
    void testRequiresConfirmationIsPendingAndDoesNotPublishSuccess() throws StripeException {
        Long paymentId = 109L;
        Long orderId = 10L;
        BigDecimal amount = new BigDecimal("41.00");
        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-109", paymentId, orderId, amount, "EUR", "pm_confirm", paymentId.toString()
        );
        when(stripePaymentService.charge(amount, "EUR", "pm_confirm", paymentId.toString(), paymentId, orderId))
                .thenReturn(new StripePaymentResult("pi_confirm", "requires_confirmation"));

        paymentService.processPayment(event);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertEquals(PaymentStatus.PENDING, paymentCaptor.getValue().getStatus());
        verify(resultProducer, never()).sendSucceeded(anyLong(), anyLong());
        verify(resultProducer, never()).sendFailed(anyLong(), anyLong(), anyString());
    }

    @Test
    void testProcessingIsPendingAndDoesNotPublishSuccess() throws StripeException {
        Long paymentId = 110L;
        Long orderId = 11L;
        BigDecimal amount = new BigDecimal("42.00");
        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-110", paymentId, orderId, amount, "EUR", "pm_processing", paymentId.toString()
        );
        when(stripePaymentService.charge(amount, "EUR", "pm_processing", paymentId.toString(), paymentId, orderId))
                .thenReturn(new StripePaymentResult("pi_processing", "processing"));

        paymentService.processPayment(event);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertEquals(PaymentStatus.PENDING, paymentCaptor.getValue().getStatus());
        verify(resultProducer, never()).sendSucceeded(anyLong(), anyLong());
        verify(resultProducer, never()).sendFailed(anyLong(), anyLong(), anyString());
    }

    @Test
    void testRequiresPaymentMethodIsFailed() throws StripeException {
        Long paymentId = 111L;
        Long orderId = 12L;
        BigDecimal amount = new BigDecimal("43.00");
        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-111", paymentId, orderId, amount, "EUR", "pm_declined", paymentId.toString()
        );
        when(stripePaymentService.charge(amount, "EUR", "pm_declined", paymentId.toString(), paymentId, orderId))
                .thenReturn(new StripePaymentResult("pi_declined", "requires_payment_method"));

        paymentService.processPayment(event);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertEquals(PaymentStatus.FAILED, paymentCaptor.getValue().getStatus());
        verify(resultProducer, never()).sendSucceeded(anyLong(), anyLong());
        verify(resultProducer).sendFailed(orderId, paymentId,
                "stripe_status:requires_payment_method");
    }

    @Test
    void ambiguousConnectionFailureStaysPendingForTheWebhook() throws StripeException {
        Long paymentId = 101L;
        Long orderId = 2L;
        BigDecimal amount = new BigDecimal("50.00");
        String stripeToken = "pm_timeout";
        String errorMessage = "Read timed out";

        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-101", paymentId, orderId, amount, "EUR", stripeToken, paymentId.toString()
        );

        StripeException stripeException = new ApiConnectionException(errorMessage);
        when(stripePaymentService.charge(amount, "EUR", stripeToken, paymentId.toString(), paymentId, orderId))
                .thenThrow(stripeException);

        paymentService.processPayment(event);

        verify(stripePaymentService).charge(amount, "EUR", stripeToken, paymentId.toString(), paymentId, orderId);
        verify(paymentRepository).save(any(Payment.class));
        // An ambiguous network failure must not publish a failure: Stripe may
        // already have charged the card and its webhook is the source of truth.
        verify(resultProducer, never()).sendFailed(anyLong(), anyLong(), anyString());
        verify(resultProducer, never()).sendSucceeded(anyLong(), anyLong());

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());

        Payment savedPayment = paymentCaptor.getValue();
        assertEquals(orderId, savedPayment.getOrderId());
        assertNull(savedPayment.getStripePaymentId());
        assertEquals(amount, savedPayment.getAmount());
        assertEquals("EUR", savedPayment.getCurrency());
        assertEquals(PaymentStatus.PENDING, savedPayment.getStatus());
    }

    @Test
    void definitiveStripeRejectionMarksThePaymentFailed() throws StripeException {
        Long paymentId = 112L;
        Long orderId = 13L;
        BigDecimal amount = new BigDecimal("44.00");
        String stripeToken = "pm_declined";
        String errorMessage = "Your card was declined";

        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-112", paymentId, orderId, amount, "EUR", stripeToken, paymentId.toString()
        );

        when(stripePaymentService.charge(amount, "EUR", stripeToken, paymentId.toString(), paymentId, orderId))
                .thenThrow(new com.stripe.exception.CardException(
                        errorMessage, "req_1", "card_declined", "number", "ch_1",
                        "generic_decline", 402, null));

        paymentService.processPayment(event);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertEquals(PaymentStatus.FAILED, paymentCaptor.getValue().getStatus());
        verify(resultProducer).sendFailed(eq(orderId), eq(paymentId),
                org.mockito.ArgumentMatchers.contains(errorMessage));
        verify(resultProducer, never()).sendSucceeded(anyLong(), anyLong());
    }

    @Test
    void testProcessPaymentWithDifferentAmounts() throws StripeException {
        // Test with small amount
        BigDecimal smallAmount = new BigDecimal("10.00");
        PaymentRequestedEvent smallEvent = new PaymentRequestedEvent("request-102", 102L, 3L, smallAmount, "EUR", "pm_small", "102");
        StripePaymentResult smallResult = new StripePaymentResult("pi_small", "succeeded");

        when(stripePaymentService.charge(smallAmount, "EUR", "pm_small", "102", 102L, 3L))
                .thenReturn(smallResult);

        paymentService.processPayment(smallEvent);

        verify(paymentRepository).save(any(Payment.class));
        verify(resultProducer).sendSucceeded(3L, 102L);

        // Test with large amount
        BigDecimal largeAmount = new BigDecimal("9999.99");
        PaymentRequestedEvent largeEvent = new PaymentRequestedEvent("request-103", 103L, 4L, largeAmount, "EUR", "pm_large", "103");
        StripePaymentResult largeResult = new StripePaymentResult("pi_large", "succeeded");

        when(stripePaymentService.charge(largeAmount, "EUR", "pm_large", "103", 103L, 4L))
                .thenReturn(largeResult);

        paymentService.processPayment(largeEvent);

        verify(paymentRepository, times(2)).save(any(Payment.class));
    }

    @Test
    void testProcessPaymentCallsRepositoryWithCorrectData() throws StripeException {
        Long paymentId = 104L;
        Long orderId = 5L;
        BigDecimal amount = new BigDecimal("149.99");
        String stripeToken = "pm_test_token";

        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-104", paymentId, orderId, amount, "EUR", stripeToken, paymentId.toString()
        );
        StripePaymentResult result = new StripePaymentResult("pi_test_intent", "succeeded");

        when(stripePaymentService.charge(amount, "EUR", stripeToken, paymentId.toString(), paymentId, orderId))
                .thenReturn(result);

        paymentService.processPayment(event);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());

        Payment captured = paymentCaptor.getValue();
        assertNotNull(captured);
        assertEquals(5L, captured.getOrderId());
        assertEquals("pi_test_intent", captured.getStripePaymentId());
        assertEquals(0, captured.getAmount().compareTo(amount));
    }

    @Test
    void testProcessPaymentRuntimeException() throws StripeException {
        Long paymentId = 105L;
        Long orderId = 6L;
        BigDecimal amount = new BigDecimal("75.00");
        String stripeToken = "pm_runtime_error";

        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-105", paymentId, orderId, amount, "EUR", stripeToken, paymentId.toString()
        );

        RuntimeException runtimeException = new RuntimeException("Unexpected error");
        when(stripePaymentService.charge(amount, "EUR", stripeToken, paymentId.toString(), paymentId, orderId))
                .thenThrow(runtimeException);

        paymentService.processPayment(event);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());

        Payment failedPayment = paymentCaptor.getValue();
        assertEquals(PaymentStatus.FAILED, failedPayment.getStatus());
        assertEquals(orderId, failedPayment.getOrderId());
    }

    @Test
    void testDuplicatePaymentIsNotChargedAgain() throws StripeException {
        Long paymentId = 106L;
        PaymentRequestedEvent event = new PaymentRequestedEvent(
            "request-106", paymentId, 7L, new BigDecimal("20.00"),
            "EUR", "pm_duplicate", paymentId.toString()
        );
        when(paymentRepository.findByPaymentId(paymentId)).thenReturn(java.util.Optional.of(new Payment()));

        paymentService.processPayment(event);

        verify(stripePaymentService, never()).charge(any(), anyString(), anyString(), anyString(), any(), any());
        verify(paymentRepository, never()).save(any(Payment.class));
        verifyNoInteractions(resultProducer);
    }

    @Test
    void testDuplicateInboxEventIsNotChargedAgain() throws StripeException {
        PaymentRequestedEvent event = new PaymentRequestedEvent(
                "duplicate-event", 107L, 8L, new BigDecimal("30.00"),
                "EUR", "pm_duplicate", "idempotency-key-107"
        );
        when(inboxEventRepository.existsById(event.eventId())).thenReturn(true);

        paymentService.processPayment(event);

        verify(inboxEventRepository, never()).saveAndFlush(any());
        verifyNoInteractions(stripePaymentService, paymentRepository, resultProducer);
    }
}
