package com.shopstack.kafka;

import com.shopstack.kafka.events.NotificationRequestedEvent;
import com.shopstack.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Kafka notification events listener.
 */
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationService notificationService;

    @KafkaListener(
        topics = "notification.requested",
        groupId = "notification-service"
    )
    public void onNotificationRequested(NotificationRequestedEvent event) {
        // Let failures escape: the Kafka error handler decides whether to retry
        // or dead-letter the event. Catching here acknowledged failed deliveries.
        notificationService.sendNotification(event);
    }
}
