package com.shopstack.service.impl;

import com.stripe.exception.ApiConnectionException;
import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.RefundResultProducer;
import com.shopstack.kafka.events.ReturnRefundRequestedEvent;
import com.shopstack.model.Payment;
import com.shopstack.model.Refund;
import com.shopstack.model.stripe.StripeRefundResult;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.repository.RefundRepository;
import com.shopstack.service.RefundRetryPolicy;
import com.shopstack.service.StripePaymentService;
import com.shopstack.utils.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Refund idempotency, amount checks and ambiguous Stripe failures.
 */
@ExtendWith(MockitoExtension.class)
class RefundServiceImplTest {

    @Mock
    private StripePaymentService stripePaymentService;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private RefundRepository refundRepository;

    @Mock
    private RefundResultProducer resultProducer;

    @Mock
    private InboxEventRepository inboxEventRepository;

    private RefundServiceImpl refundService;
    private Payment payment;
    private ReturnRefundRequestedEvent event;

    @BeforeEach
    void setUp() {
        refundService = new RefundServiceImpl(stripePaymentService, paymentRepository,
                refundRepository, resultProducer, inboxEventRepository,
                new RefundRetryPolicy(Duration.ofMinutes(1), Duration.ofMinutes(10), 5));

        payment = new Payment();
        payment.setPaymentId(100L);
        payment.setOrderId(50L);
        payment.setStripePaymentId("pi_123");
        payment.setAmount(new BigDecimal("22.00"));
        payment.setCurrency("EUR");
        payment.setStatus(PaymentStatus.SUCCEEDED);

        event = new ReturnRefundRequestedEvent(
                "refund-event-1", 77L, 50L, new BigDecimal("11.00"),
                "EUR", "return-refund-77");
    }

    @Test
    void refundsAnApprovedReturnAndPublishesTheResult() throws Exception {
        when(inboxEventRepository.existsById("refund-event-1")).thenReturn(false);
        when(paymentRepository.findFirstByOrderIdAndStatusOrderByIdDesc(50L, PaymentStatus.SUCCEEDED))
                .thenReturn(Optional.of(payment));
        when(refundRepository.findByReturnId(77L)).thenReturn(Optional.empty());
        when(stripePaymentService.refund(new BigDecimal("11.00"), "EUR", "pi_123",
                "return-refund-77", 77L))
                .thenReturn(new StripeRefundResult("re_123", "succeeded"));

        refundService.processRefund(event);

        ArgumentCaptor<Refund> refundCaptor = ArgumentCaptor.forClass(Refund.class);
        verify(refundRepository, org.mockito.Mockito.atLeastOnce()).save(refundCaptor.capture());
        Refund saved = refundCaptor.getAllValues().get(refundCaptor.getAllValues().size() - 1);
        assertEquals(PaymentStatus.SUCCEEDED, saved.getStatus());
        assertEquals("re_123", saved.getStripeRefundId());
        assertEquals(new BigDecimal("11.00"), saved.getAmount());
        verify(resultProducer).send(77L, 50L, PaymentStatus.SUCCEEDED, null);
    }

    @Test
    void aRedeliveredRequestIsIgnoredByTheInbox() throws Exception {
        when(inboxEventRepository.existsById("refund-event-1")).thenReturn(true);

        refundService.processRefund(event);

        verify(paymentRepository, never()).findFirstByOrderIdAndStatusOrderByIdDesc(anyLong(), any());
        verify(stripePaymentService, never()).refund(any(), anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void anAlreadySucceededRefundIsNotSentToStripeAgain() throws Exception {
        Refund existing = new Refund();
        existing.setReturnId(77L);
        existing.setStatus(PaymentStatus.SUCCEEDED);
        when(inboxEventRepository.existsById("refund-event-1")).thenReturn(false);
        when(refundRepository.findByReturnId(77L)).thenReturn(Optional.of(existing));

        refundService.processRefund(event);

        verify(stripePaymentService, never()).refund(any(), anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void aMissingSuccessfulPaymentFailsTheRefund() {
        when(inboxEventRepository.existsById("refund-event-1")).thenReturn(false);
        when(refundRepository.findByReturnId(77L)).thenReturn(Optional.empty());
        when(paymentRepository.findFirstByOrderIdAndStatusOrderByIdDesc(50L, PaymentStatus.SUCCEEDED))
                .thenReturn(Optional.empty());

        refundService.processRefund(event);

        ArgumentCaptor<Refund> refundCaptor = ArgumentCaptor.forClass(Refund.class);
        verify(refundRepository).save(refundCaptor.capture());
        assertEquals(PaymentStatus.FAILED, refundCaptor.getValue().getStatus());
        verify(resultProducer).send(77L, 50L, PaymentStatus.FAILED, "successful_payment_not_found");
    }

    @Test
    void anAmountAboveTheChargeIsRejectedBeforeStripe() throws Exception {
        when(inboxEventRepository.existsById(anyString())).thenReturn(false);
        when(refundRepository.findByReturnId(78L)).thenReturn(Optional.empty());
        when(paymentRepository.findFirstByOrderIdAndStatusOrderByIdDesc(50L, PaymentStatus.SUCCEEDED))
                .thenReturn(Optional.of(payment));
        ReturnRefundRequestedEvent tooMuch = new ReturnRefundRequestedEvent(
                "refund-event-2", 78L, 50L, new BigDecimal("30.00"), "EUR", "return-refund-78");

        refundService.processRefund(tooMuch);

        verify(stripePaymentService, never()).refund(any(), anyString(), anyString(), anyString(), anyLong());
        verify(resultProducer).send(eq(78L), eq(50L), eq(PaymentStatus.FAILED),
                eq("refund_amount_mismatch"));
    }

    @Test
    void anAmbiguousConnectionFailureStaysPending() throws Exception {
        when(inboxEventRepository.existsById("refund-event-1")).thenReturn(false);
        when(refundRepository.findByReturnId(77L)).thenReturn(Optional.empty());
        when(paymentRepository.findFirstByOrderIdAndStatusOrderByIdDesc(50L, PaymentStatus.SUCCEEDED))
                .thenReturn(Optional.of(payment));
        when(stripePaymentService.refund(any(), anyString(), anyString(), anyString(), anyLong()))
                .thenThrow(new ApiConnectionException("read timeout"));

        refundService.processRefund(event);

        ArgumentCaptor<Refund> refundCaptor = ArgumentCaptor.forClass(Refund.class);
        verify(refundRepository).saveAndFlush(refundCaptor.capture());
        assertEquals(PaymentStatus.PENDING, refundCaptor.getValue().getStatus());
        verify(resultProducer, never()).send(anyLong(), anyLong(), any(), anyString());
    }
}
