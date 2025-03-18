package com.shopstack.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopstack.kafka.events.NotificationRequestedEvent;
import com.shopstack.kafka.events.PaymentRequestedEvent;
import com.shopstack.kafka.events.ReturnRefundRequestedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisher {

    private static final int BATCH_SIZE = 100;
    private static final long STALE_CLAIM_SECONDS = 60;

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:1000}")
    @Transactional
    public void publishPendingEvents() {
        String owner = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();
        int claimed = outboxEventRepository.claimPending(
                now, now.minusSeconds(STALE_CLAIM_SECONDS), owner, BATCH_SIZE);
        if (claimed == 0) {
            return;
        }

        List<OutboxEvent> events = outboxEventRepository
                .findByClaimedByAndPublishedAtIsNullOrderByCreatedAtAsc(owner);
        for (OutboxEvent event : events) {
            publish(event);
        }
    }

    private void publish(OutboxEvent event) {
        try {
            Object payload = deserializePayload(event);
            kafkaTemplate.send(event.getTopic(), event.getMessageKey(), payload).get(10, TimeUnit.SECONDS);
            event.markPublished();
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            event.markFailed(exception);
            log.error("Outbox event {} could not be published; retry scheduled", event.getEventId(), exception);
        }
        outboxEventRepository.save(event);
    }

    private Object deserializePayload(OutboxEvent event) throws Exception {
        if (PaymentRequestedEvent.class.getName().equals(event.getEventType())) {
            return objectMapper.readValue(event.getPayload(), PaymentRequestedEvent.class);
        }
        if (NotificationRequestedEvent.class.getName().equals(event.getEventType())) {
            return objectMapper.readValue(event.getPayload(), NotificationRequestedEvent.class);
        }
        if (ReturnRefundRequestedEvent.class.getName().equals(event.getEventType())) {
            return objectMapper.readValue(event.getPayload(), ReturnRefundRequestedEvent.class);
        }
        throw new IllegalArgumentException("Unsupported outbox event type: " + event.getEventType());
    }
}
