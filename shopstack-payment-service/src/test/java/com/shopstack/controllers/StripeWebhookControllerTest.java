package com.shopstack.controllers;

import com.shopstack.service.StripeWebhookService;
import com.stripe.Stripe;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HTTP mapping for Stripe webhook outcomes. A valid Stripe signature is built
 * with the same HMAC-SHA256 scheme Stripe uses.
 */
@ExtendWith(MockitoExtension.class)
class StripeWebhookControllerTest {

    private static final String SECRET = "whsec_test_secret";

    @Mock
    private StripeWebhookService webhookService;

    private StripeWebhookController controller;

    @BeforeEach
    void setUp() {
        controller = new StripeWebhookController(webhookService, SECRET);
    }

    @Test
    void unknownPaymentReturnsRetryableServiceUnavailable() throws Exception {
        when(webhookService.handle(eq("evt_test"), eq("payment_intent.succeeded"), eq("pi_test"),
                eq(4999L), eq("eur"), any(), any(), anyString()))
                .thenReturn(StripeWebhookService.Outcome.UNKNOWN_PAYMENT);

        String payload = eventPayload();
        ResponseEntity<String> response = controller.handle(payload, sign(payload));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("unknown_payment", response.getBody());
        assertEquals("60", response.getHeaders().getFirst("Retry-After"));
    }

    @Test
    void amountMismatchReturnsConflict() throws Exception {
        when(webhookService.handle(eq("evt_test"), eq("payment_intent.succeeded"), eq("pi_test"),
                anyLong(), anyString(), any(), any(), anyString()))
                .thenReturn(StripeWebhookService.Outcome.MISMATCH);

        String payload = eventPayload();
        ResponseEntity<String> response = controller.handle(payload, sign(payload));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("payment_mismatch", response.getBody());
    }

    @Test
    void processedEventReturnsOkAndPassesTheRawPayload() throws Exception {
        when(webhookService.handle(eq("evt_test"), eq("payment_intent.succeeded"), eq("pi_test"),
                anyLong(), anyString(), any(), any(), anyString()))
                .thenReturn(StripeWebhookService.Outcome.PROCESSED);

        String payload = eventPayload();
        ResponseEntity<String> response = controller.handle(payload, sign(payload));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("processed", response.getBody());
        verify(webhookService).handle(eq("evt_test"), eq("payment_intent.succeeded"), eq("pi_test"),
                anyLong(), anyString(), any(), any(), eq(payload));
    }

    @Test
    void processingFailureIsNotAcknowledgedWithOk() {
        when(webhookService.handle(anyString(), anyString(), anyString(),
                anyLong(), anyString(), any(), any(), anyString()))
                .thenThrow(new IllegalStateException("outbox unavailable"));

        String payload = eventPayload();

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> controller.handle(payload, sign(payload)));
    }

    @Test
    void invalidSignatureIsRejected() {
        ResponseEntity<String> response = controller.handle(eventPayload(), "t=123,v1=deadbeef");

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("invalid_signature", response.getBody());
    }

    private String eventPayload() {
        return """
                {
                  "id": "evt_test",
                  "object": "event",
                  "api_version": "%s",
                  "created": 1735689600,
                  "type": "payment_intent.succeeded",
                  "livemode": false,
                  "pending_webhooks": 0,
                  "request": {"id": null, "idempotency_key": null},
                  "data": {
                    "object": {
                      "id": "pi_test",
                      "object": "payment_intent",
                      "amount": 4999,
                      "currency": "eur",
                      "status": "succeeded"
                    }
                  }
                }
                """.formatted(Stripe.API_VERSION);
    }

    /**
     * Builds the Stripe-Signature header: t=timestamp,v1=hex(HMAC-SHA256).
     */
    private String sign(String payload) throws Exception {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = HexFormat.of().formatHex(
                mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8)));
        return "t=" + timestamp + ",v1=" + signature;
    }
}
