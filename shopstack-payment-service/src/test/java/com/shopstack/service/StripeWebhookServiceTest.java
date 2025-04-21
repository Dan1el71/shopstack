package com.shopstack.service;

import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.PaymentResultProducer;
import com.shopstack.model.Payment;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.utils.PaymentStatus;
import com.shopstack.webhook.StripeWebhookEvent;
import com.shopstack.webhook.StripeWebhookEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StripeWebhookServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentResultProducer paymentResultProducer;

    @Mock
    private InboxEventRepository inboxEventRepository;

    @Mock
    private StripeWebhookEventRepository webhookEventRepository;

    private StripeWebhookService service;
    private Payment payment;

    @BeforeEach
    void setUp() {
        service = new StripeWebhookService(paymentRepository, paymentResultProducer, inboxEventRepository, webhookEventRepository);
        payment = new Payment();
        payment.setPaymentId(7L);
        payment.setOrderId(11L);
        payment.setStripePaymentId("pi_123");
        payment.setAmount(new BigDecimal("49.99"));
        payment.setCurrency("EUR");
    }

    @Test
    void succeededEventMarksPaymentAndPublishes() {
        when(paymentRepository.findByStripePaymentId("pi_123")).thenReturn(Optional.of(payment));

        var outcome = service.handle("evt_1", "payment_intent.succeeded", "pi_123",
                4999L, "eur", null, null, "{}");

        assertEquals(StripeWebhookService.Outcome.PROCESSED, outcome);
        assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        verify(inboxEventRepository).saveAndFlush(any());
        verify(paymentResultProducer).sendSucceeded(11L, 7L);
    }

    @Test
    void pendingPaymentIsCompletedByTheSucceededWebhook() {
        payment.setStatus(PaymentStatus.PENDING);
        when(paymentRepository.findByStripePaymentId("pi_123")).thenReturn(Optional.of(payment));

        var outcome = service.handle("evt_pending", "payment_intent.succeeded", "pi_123",
                4999L, "EUR", null, null, "{}");

        assertEquals(StripeWebhookService.Outcome.PROCESSED, outcome);
        assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        verify(paymentResultProducer).sendSucceeded(11L, 7L);
    }

    @Test
    void succeededWebhookRepairsAPaymentPreviouslyMarkedFailed() {
        payment.setStatus(PaymentStatus.FAILED);
        when(paymentRepository.findByStripePaymentId("pi_123")).thenReturn(Optional.of(payment));

        var outcome = service.handle("evt_recovered", "payment_intent.succeeded", "pi_123",
                4999L, "EUR", null, null, "{}");

        assertEquals(StripeWebhookService.Outcome.PROCESSED, outcome);
        assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        verify(paymentRepository).save(payment);
        verify(paymentResultProducer).sendSucceeded(11L, 7L);
    }

    @Test
    void succeededWebhookRecoversAPendingPaymentThroughIntentMetadata() {
        payment.setStatus(PaymentStatus.PENDING);
        payment.setStripePaymentId(null);
        when(paymentRepository.findByStripePaymentId("pi_late")).thenReturn(Optional.empty());
        when(paymentRepository.findByPaymentId(7L)).thenReturn(Optional.of(payment));

        var outcome = service.handle("evt_late", "payment_intent.succeeded", "pi_late",
                4999L, "EUR", null, Map.of("paymentId", "7", "orderId", "11"), "{}");

        assertEquals(StripeWebhookService.Outcome.PROCESSED, outcome);
        assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        assertEquals("pi_late", payment.getStripePaymentId());
        verify(paymentResultProducer).sendSucceeded(11L, 7L);
    }

    @Test
    void failedWebhookNeverDowngradesASucceededPayment() {
        payment.setStatus(PaymentStatus.SUCCEEDED);
        when(paymentRepository.findByStripePaymentId("pi_123")).thenReturn(Optional.of(payment));

        var outcome = service.handle("evt_late_failure", "payment_intent.payment_failed", "pi_123",
                4999L, "EUR", "late failure", null, "{}");

        assertEquals(StripeWebhookService.Outcome.IGNORED, outcome);
        assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        verify(paymentResultProducer, never()).sendFailed(any(), any(), any());
    }

    @Test
    void failedEventMarksPaymentAndPublishesTheReason() {
        when(paymentRepository.findByStripePaymentId("pi_123")).thenReturn(Optional.of(payment));

        var outcome = service.handle("evt_2", "payment_intent.payment_failed", "pi_123",
                4999L, "EUR", "card declined", null, "{}");

        assertEquals(StripeWebhookService.Outcome.PROCESSED, outcome);
        assertEquals(PaymentStatus.FAILED, payment.getStatus());
        verify(paymentResultProducer).sendFailed(11L, 7L, "card declined");
    }

    @Test
    void replayedEventIsIgnoredByTheInbox() {
        when(inboxEventRepository.existsById("stripe:evt_3")).thenReturn(true);

        var outcome = service.handle("evt_3", "payment_intent.succeeded", "pi_123",
                4999L, "EUR", null, null, "{}");

        assertEquals(StripeWebhookService.Outcome.DUPLICATE, outcome);
        verifyNoInteractions(paymentRepository, paymentResultProducer);
    }

    @Test
    void amountOrCurrencyMismatchIsRejected() {
        when(paymentRepository.findByStripePaymentId("pi_123")).thenReturn(Optional.of(payment));

        var wrongAmount = service.handle("evt_4", "payment_intent.succeeded", "pi_123",
                100L, "EUR", null, null, "{}");
        var wrongCurrency = service.handle("evt_5", "payment_intent.succeeded", "pi_123",
                4999L, "USD", null, null, "{}");

        assertEquals(StripeWebhookService.Outcome.MISMATCH, wrongAmount);
        assertEquals(StripeWebhookService.Outcome.MISMATCH, wrongCurrency);
        assertNull(payment.getStatus());
        verify(inboxEventRepository, never()).saveAndFlush(any());
        ArgumentCaptor<StripeWebhookEvent> captor = ArgumentCaptor.forClass(StripeWebhookEvent.class);
        verify(webhookEventRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        assertEquals("MISMATCH", captor.getAllValues().get(0).getOutcome());
        assertEquals("MISMATCH", captor.getAllValues().get(1).getOutcome());
        verifyNoInteractions(paymentResultProducer);
    }

    @Test
    void alreadyFinalPaymentIsNotPublishedTwice() {
        payment.setStatus(PaymentStatus.SUCCEEDED);
        when(paymentRepository.findByStripePaymentId("pi_123")).thenReturn(Optional.of(payment));

        var outcome = service.handle("evt_6", "payment_intent.succeeded", "pi_123",
                4999L, "EUR", null, null, "{}");

        assertEquals(StripeWebhookService.Outcome.DUPLICATE, outcome);
        verifyNoInteractions(paymentResultProducer);
    }

    @Test
    void unknownPaymentIsRecordedForReconciliation() {
        when(paymentRepository.findByStripePaymentId("pi_missing")).thenReturn(Optional.empty());

        var outcome = service.handle("evt_7", "payment_intent.succeeded", "pi_missing",
                4999L, "EUR", null, null, "{\"id\":\"evt_7\"}");

        assertEquals(StripeWebhookService.Outcome.UNKNOWN_PAYMENT, outcome);
        ArgumentCaptor<StripeWebhookEvent> captor = ArgumentCaptor.forClass(StripeWebhookEvent.class);
        verify(webhookEventRepository).save(captor.capture());
        StripeWebhookEvent saved = captor.getValue();
        assertEquals("evt_7", saved.getEventId());
        assertEquals("UNKNOWN_PAYMENT", saved.getOutcome());
        assertEquals("{\"id\":\"evt_7\"}", saved.getPayload());
        assertNull(saved.getProcessedAt());
        verifyNoInteractions(paymentResultProducer);
    }

    @Test
    void aStoredUnknownEventIsProcessedOnTheNextDelivery() {
        StripeWebhookEvent stored = new StripeWebhookEvent("evt_retry", "payment_intent.succeeded",
                "pi_123", "{\"id\":\"evt_retry\"}");
        stored.setOutcome(StripeWebhookService.Outcome.UNKNOWN_PAYMENT.name());
        when(webhookEventRepository.findById("evt_retry")).thenReturn(Optional.of(stored));
        when(paymentRepository.findByStripePaymentId("pi_123")).thenReturn(Optional.of(payment));

        var outcome = service.handle("evt_retry", "payment_intent.succeeded", "pi_123",
                4999L, "EUR", null, null, "{\"id\":\"evt_retry\"}");

        assertEquals(StripeWebhookService.Outcome.PROCESSED, outcome);
        assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        assertEquals("PROCESSED", stored.getOutcome());
        assertEquals(2, stored.getAttempts());
        assertNotNull(stored.getProcessedAt());
        verify(paymentResultProducer).sendSucceeded(11L, 7L);
    }

    @Test
    void nonPaymentEventIsIgnored() {
        when(paymentRepository.findByStripePaymentId("pi_123")).thenReturn(Optional.of(payment));

        var outcome = service.handle("evt_8", "customer.created", "pi_123",
                null, null, null, null, "{}");

        assertEquals(StripeWebhookService.Outcome.IGNORED, outcome);
        verify(inboxEventRepository).saveAndFlush(any());
        verify(paymentResultProducer, never()).sendSucceeded(any(), any());
    }
}
