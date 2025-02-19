package com.shopstack.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopstack.kafka.events.NotificationRequestedEvent;
import com.shopstack.model.Notification;
import com.shopstack.model.NotificationContent;
import com.shopstack.repository.NotificationRepository;
import com.shopstack.service.NotificationSender;
import com.shopstack.service.NotificationSenderFactory;
import com.shopstack.service.NotificationService;
import com.shopstack.service.NotificationTemplate;
import com.shopstack.utils.NotificationStatus;
import com.shopstack.utils.NotificationType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

/**
 * Notification service implementation.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationServiceImpl implements NotificationService {

    /**
     * Notification repository.
     */
    private final NotificationRepository notificationRepository;

    /**
     * Notification sender factory.
     */
    private final NotificationSenderFactory senderFactory;

    /**
     * Notifications' templates.
     */
    private final Map<NotificationType, NotificationTemplate> templates;

    /**
     * Explicit retry boundary; a proxied @Retryable self-call would never run.
     */
    private final RetryTemplate notificationRetryTemplate;

    /**
     * Sends the notification. A Kafka redelivery of the same event id reuses the
     * stored row and is skipped once the notification was actually sent.
     *
     * @param event is the event from Kafka topic.
     */
    @Override
    public void sendNotification(NotificationRequestedEvent event) {
        String eventId = resolveEventId(event);
        Notification existing = notificationRepository.findFirstByEventId(eventId).orElse(null);
        if (existing != null && existing.getStatus() == NotificationStatus.SENT) {
            log.info("Ignoring already sent notification for event {}", eventId);
            return;
        }

        Notification notification = existing != null ? existing : buildNotification(event, eventId);
        notification.setStatus(NotificationStatus.PENDING);
        notification.setLastError(null);
        notification = notificationRepository.save(notification);
        Notification saved = notification;

        try {
            notificationRetryTemplate.execute(context -> {
                saved.setRetryCount(saved.getRetryCount() + 1);
                log.info("Attempting to send notification (attempt {})", saved.getRetryCount());

                NotificationTemplate template = templates.get(event.notificationType());
                NotificationContent content = template.build(event.payload());

                NotificationSender sender = senderFactory.getSender(event.contactType().toString());
                sender.send(event.contact(), content);

                saved.setStatus(NotificationStatus.SENT);
                saved.setSentAt(LocalDateTime.ofInstant(Instant.now(), ZoneId.systemDefault()));
                notificationRepository.save(saved);
                log.info("Notification sent successfully after {} attempts", saved.getRetryCount());
                return null;
            });
        } catch (Exception exception) {
            saved.setStatus(NotificationStatus.FAILED);
            saved.setLastError(limit(exception.getMessage()));
            notificationRepository.save(saved);
            log.error("Notification failed after {} attempts", saved.getRetryCount(), exception);
            throw new NotificationDeliveryException(
                    "notification_delivery_failed:" + eventId, exception);
        }
    }

    private Notification buildNotification(NotificationRequestedEvent event, String eventId) {
        Notification notification = Notification.builder()
                .eventId(eventId)
                .notificationType(event.notificationType())
                .contact(event.contact())
                .contactType(event.contactType())
                .status(NotificationStatus.PENDING)
                .retryCount(0)
                .build();
        try {
            notification.setPayload(new ObjectMapper().writeValueAsString(event.payload()));
        } catch (JsonProcessingException exception) {
            throw new NotificationDeliveryException("notification_payload_invalid", exception);
        }
        return notification;
    }

    /**
     * Uses the producer's event id, falling back to a deterministic id for
     * messages produced before the field existed.
     */
    private String resolveEventId(NotificationRequestedEvent event) {
        if (event.eventId() != null && !event.eventId().isBlank()) {
            return event.eventId();
        }
        String source = event.notificationType() + ":" + event.contact() + ":" + event.payload();
        return UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private String limit(String message) {
        if (message == null) {
            return null;
        }
        return message.substring(0, Math.min(message.length(), 500));
    }

    /**
     * Signals a delivery failure to the Kafka listener so the configured error
     * handler can retry or route the event, instead of acknowledging it.
     */
    public static class NotificationDeliveryException extends RuntimeException {
        public NotificationDeliveryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
