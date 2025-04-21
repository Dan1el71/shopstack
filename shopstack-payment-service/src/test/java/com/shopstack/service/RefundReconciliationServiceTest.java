package com.shopstack.service;

import com.stripe.exception.ApiConnectionException;
import com.shopstack.kafka.RefundResultProducer;
import com.shopstack.model.Payment;
import com.shopstack.model.Refund;
import com.shopstack.model.stripe.StripeRefundResult;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.repository.RefundRepository;
import com.shopstack.utils.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Refund reconciliation: stable idempotency key, backoff, terminal failure and
 * result publication.
 */
@ExtendWith(MockitoExtension.class)
class RefundReconciliationServiceTest {

    @Mock
    private StripePaymentService stripePaymentService;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private RefundRepository refundRepository;

    @Mock
    private RefundResultProducer resultProducer;

    @Mock
    private RefundReconciliationMetrics metrics;

    private RefundReconciliationService service;
    private Refund refund;
    private Payment payment;

    @BeforeEach
    void setUp() {
        service = new RefundReconciliationService(stripePaymentService, paymentRepository,
                refundRepository, resultProducer,
                new RefundRetryPolicy(Duration.ofMinutes(1), Duration.ofMinutes(10), 3),
                metrics);

        payment = new Payment();
        payment.setPaymentId(100L);
        payment.setOrderId(50L);
        payment.setStripePaymentId("pi_123");
        payment.setAmount(new BigDecimal("22.00"));
        payment.setCurrency("EUR");
        payment.setStatus(PaymentStatus.SUCCEEDED);

        refund = new Refund();
        refund.setId(5L);
        refund.setReturnId(77L);
        refund.setOrderId(50L);
        refund.setPaymentId(100L);
        refund.setAmount(new BigDecimal("11.00"));
        refund.setCurrency("EUR");
        refund.setStatus(PaymentStatus.PENDING);
        refund.setAttempts(1);
    }

    @Test
    void aSucceededRetryPublishesTheResultOnce() throws Exception {
        when(refundRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(refund));
        when(paymentRepository.findByPaymentId(100L)).thenReturn(Optional.of(payment));
        when(stripePaymentService.refund(new BigDecimal("11.00"), "EUR", "pi_123",
                "return-refund-77", 77L))
                .thenReturn(new StripeRefundResult("re_123", "succeeded"));

        service.reconcile(5L);

        assertEquals(PaymentStatus.SUCCEEDED, refund.getStatus());
        assertEquals(2, refund.getAttempts());
        assertNull(refund.getNextAttemptAt());
        verify(resultProducer).send(77L, 50L, PaymentStatus.SUCCEEDED, null);
        verify(metrics).record(RefundReconciliationMetrics.OUTCOME_SUCCEEDED);
    }

    @Test
    void anAmbiguousRetryStaysPendingWithBackoff() throws Exception {
        when(refundRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(refund));
        when(paymentRepository.findByPaymentId(100L)).thenReturn(Optional.of(payment));
        when(stripePaymentService.refund(any(), anyString(), anyString(), anyString(), anyLong()))
                .thenThrow(new ApiConnectionException("timeout"));

        service.reconcile(5L);

        assertEquals(PaymentStatus.PENDING, refund.getStatus());
        assertNotNull(refund.getNextAttemptAt());
        assertEquals(2, refund.getAttempts());
        verify(resultProducer, never()).send(anyLong(), anyLong(), any(), anyString());
        verify(metrics).record(RefundReconciliationMetrics.OUTCOME_PENDING);
    }

    @Test
    void exhaustsRetriesAndPublishesAFailure() throws Exception {
        refund.setAttempts(3);
        when(refundRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(refund));

        service.reconcile(5L);

        assertEquals(PaymentStatus.FAILED, refund.getStatus());
        assertEquals("refund_reconciliation_exhausted", refund.getErrorMessage());
        assertNull(refund.getNextAttemptAt());
        verify(resultProducer).send(77L, 50L, PaymentStatus.FAILED,
                "refund_reconciliation_exhausted");
        verify(metrics).record(RefundReconciliationMetrics.OUTCOME_EXHAUSTED);
        verify(stripePaymentService, never()).refund(any(), anyString(), anyString(),
                anyString(), anyLong());
    }

    @Test
    void aStripePendingRefundKeepsARetryScheduled() throws Exception {
        when(refundRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(refund));
        when(paymentRepository.findByPaymentId(100L)).thenReturn(Optional.of(payment));
        when(stripePaymentService.refund(any(), anyString(), anyString(), anyString(), anyLong()))
                .thenReturn(new StripeRefundResult("re_123", "pending"));

        service.reconcile(5L);

        assertEquals(PaymentStatus.PENDING, refund.getStatus());
        assertNotNull(refund.getNextAttemptAt());
        verify(metrics).record(RefundReconciliationMetrics.OUTCOME_PENDING);
        verify(resultProducer, never()).send(anyLong(), anyLong(), any(), anyString());
    }

    @Test
    void ignoresRefundsThatAlreadyReachedATerminalState() throws Exception {
        refund.setStatus(PaymentStatus.SUCCEEDED);
        when(refundRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(refund));

        service.reconcile(5L);

        verify(stripePaymentService, never()).refund(any(), anyString(), anyString(),
                anyString(), anyLong());
        verify(refundRepository, never()).save(any(Refund.class));
    }

    @Test
    void theBackoffDoublesAndIsCapped() {
        RefundRetryPolicy policy = new RefundRetryPolicy(
                Duration.ofMinutes(1), Duration.ofMinutes(5), 10);
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 12, 0);

        assertEquals(now.plusMinutes(1), policy.nextAttempt(1, now));
        assertEquals(now.plusMinutes(2), policy.nextAttempt(2, now));
        assertEquals(now.plusMinutes(4), policy.nextAttempt(3, now));
        assertEquals(now.plusMinutes(5), policy.nextAttempt(4, now));
        assertEquals(now.plusMinutes(5), policy.nextAttempt(9, now));
    }
}
