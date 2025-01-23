package com.shopstack.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopstack.kafka.events.PaymentRequestedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new OutboxPublisher(outboxEventRepository, new ObjectMapper(), kafkaTemplate);
    }

    @Test
    void publishesAndMarksOutboxEvent() {
        OutboxEvent event = createEvent();
        when(outboxEventRepository.claimPending(any(), any(), anyString(), anyInt())).thenReturn(1);
        when(outboxEventRepository.findByClaimedByAndPublishedAtIsNullOrderByCreatedAtAsc(anyString()))
                .thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("payment.requested"), eq("1"), any()))
                .thenReturn(CompletableFuture.completedFuture(null));

        publisher.publishPendingEvents();

        assertNotNull(event.getPublishedAt());
        assertNull(event.getPayload());
        assertNull(event.getClaimedBy());
        verify(outboxEventRepository).save(event);
    }

    @Test
    void retainsFailedOutboxEventForRetry() {
        OutboxEvent event = createEvent();
        CompletableFuture<SendResult<String, Object>> failedSend = new CompletableFuture<>();
        failedSend.completeExceptionally(new IllegalStateException("Kafka unavailable"));
        when(outboxEventRepository.claimPending(any(), any(), anyString(), anyInt())).thenReturn(1);
        when(outboxEventRepository.findByClaimedByAndPublishedAtIsNullOrderByCreatedAtAsc(anyString()))
                .thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("payment.requested"), eq("1"), any())).thenReturn(failedSend);

        publisher.publishPendingEvents();

        assertNull(event.getPublishedAt());
        assertNotNull(event.getPayload());
        assertEquals(1, event.getAttemptCount());
        assertNotNull(event.getLastError());
        assertNull(event.getClaimedBy());
        verify(outboxEventRepository).save(event);
    }

    @Test
    void twoPublishersDoNotPublishTheSameClaimedRows() {
        OutboxEvent event = createEvent();
        // The atomic claim gives the first publisher the row and the second none.
        when(outboxEventRepository.claimPending(any(), any(), anyString(), anyInt())).thenReturn(1, 0);
        when(outboxEventRepository.findByClaimedByAndPublishedAtIsNullOrderByCreatedAtAsc(anyString()))
                .thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("payment.requested"), eq("1"), any()))
                .thenReturn(CompletableFuture.completedFuture(null));

        publisher.publishPendingEvents();
        publisher.publishPendingEvents();

        verify(outboxEventRepository, times(2)).claimPending(any(), any(), anyString(), anyInt());
        verify(kafkaTemplate, times(1)).send(eq("payment.requested"), eq("1"), any());
    }

    private OutboxEvent createEvent() {
        PaymentRequestedEvent payload = new PaymentRequestedEvent(
                "event-1", 100L, 1L, BigDecimal.TEN, "EUR", "pm_test", "idem-1"
        );
        try {
            return new OutboxEvent(
                    payload.eventId(), "payment.requested", "1", payload.getClass().getName(),
                    new ObjectMapper().writeValueAsString(payload)
            );
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }
}
