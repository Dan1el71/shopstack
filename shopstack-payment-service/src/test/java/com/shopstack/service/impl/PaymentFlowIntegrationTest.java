package com.shopstack.service.impl;

import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.events.PaymentRequestedEvent;
import com.shopstack.model.Payment;
import com.shopstack.model.stripe.StripePaymentResult;
import com.shopstack.outbox.OutboxEvent;
import com.shopstack.outbox.OutboxEventRepository;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.service.PaymentService;
import com.shopstack.service.StripePaymentService;
import com.shopstack.service.StripeWebhookService;
import com.shopstack.utils.PaymentStatus;
import com.shopstack.webhook.StripeWebhookEventRepository;
import com.stripe.exception.ApiConnectionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Payment-service flow with Stripe mocked out and every other bean real
 * (H2, JPA, inbox and transactional outbox). This is the seam the black-box
 * {@code shopstack-it} suite cannot exercise because it does not boot this
 * service.
 */
@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.bootstrap-servers=localhost:1234",
        "app.outbox.publisher.enabled=false",
        "spring.jpa.show-sql=false"
})
@ActiveProfiles("test")
class PaymentFlowIntegrationTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private StripeWebhookService webhookService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private InboxEventRepository inboxEventRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private StripeWebhookEventRepository webhookEventRepository;

    @MockitoBean
    private StripePaymentService stripePaymentService;

    @BeforeEach
    void clearState() {
        outboxEventRepository.deleteAll();
        inboxEventRepository.deleteAll();
        paymentRepository.deleteAll();
        webhookEventRepository.deleteAll();
    }

    @Test
    void timeoutThenSucceededWebhookCompletesThePaymentExactlyOnce() throws Exception {
        Long paymentId = 901L;
        Long orderId = 501L;
        PaymentRequestedEvent request = new PaymentRequestedEvent(
                "request-timeout", paymentId, orderId, new BigDecimal("49.99"),
                "EUR", "pm_card_visa", "attempt-key-1");
        when(stripePaymentService.charge(any(), anyString(), anyString(), anyString(),
                anyLong(), anyLong()))
                .thenThrow(new ApiConnectionException("read timeout"));

        paymentService.processPayment(request);

        Payment pending = paymentRepository.findByPaymentId(paymentId).orElseThrow();
        assertThat(pending.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(pending.getStripePaymentId()).isNull();
        assertThat(outboxEventRepository.findAll()).isEmpty();

        var outcome = webhookService.handle("evt_late_success", "payment_intent.succeeded",
                "pi_late", 4999L, "eur", null,
                Map.of("paymentId", paymentId.toString(), "orderId", orderId.toString()), "{}");

        assertThat(outcome).isEqualTo(StripeWebhookService.Outcome.PROCESSED);
        Payment succeeded = paymentRepository.findByPaymentId(paymentId).orElseThrow();
        assertThat(succeeded.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(succeeded.getStripePaymentId()).isEqualTo("pi_late");

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().getTopic()).isEqualTo("payment.result");
        assertThat(events.getFirst().getPayload()).contains("\"SUCCEEDED\"");

        var duplicate = webhookService.handle("evt_late_success", "payment_intent.succeeded",
                "pi_late", 4999L, "eur", null,
                Map.of("paymentId", paymentId.toString()), "{}");
        assertThat(duplicate).isEqualTo(StripeWebhookService.Outcome.DUPLICATE);
        assertThat(outboxEventRepository.findAll()).hasSize(1);
    }

    @Test
    void succeededWebhookRepairsAPaymentThatWasMarkedFailed() {
        Long paymentId = 902L;
        Long orderId = 502L;
        Payment failed = new Payment(paymentId, orderId, "pi_failed", new BigDecimal("30.00"),
                "EUR", PaymentStatus.FAILED);
        paymentRepository.save(failed);

        var outcome = webhookService.handle("evt_repair", "payment_intent.succeeded",
                "pi_failed", 3000L, "EUR", null, null, "{}");

        assertThat(outcome).isEqualTo(StripeWebhookService.Outcome.PROCESSED);
        assertThat(paymentRepository.findByPaymentId(paymentId).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(outboxEventRepository.findAll()).hasSize(1);
    }

    @Test
    void successfulChargePublishesOneSuccessResult() throws Exception {
        Long paymentId = 903L;
        Long orderId = 503L;
        PaymentRequestedEvent request = new PaymentRequestedEvent(
                "request-success", paymentId, orderId, new BigDecimal("12.00"),
                "EUR", "pm_card_visa", "attempt-key-3");
        when(stripePaymentService.charge(any(), anyString(), anyString(), anyString(),
                anyLong(), anyLong()))
                .thenReturn(new StripePaymentResult("pi_success", "succeeded"));

        paymentService.processPayment(request);

        Payment payment = paymentRepository.findByPaymentId(paymentId).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.getStripePaymentId()).isEqualTo("pi_success");
        assertThat(outboxEventRepository.findAll()).hasSize(1);
    }
}
