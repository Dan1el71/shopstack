package com.shopstack.model;

import com.shopstack.model.base.BaseEntity;
import com.shopstack.utils.ContactType;
import com.shopstack.utils.NotificationStatus;
import com.shopstack.utils.NotificationType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * JPA Entity for notification.
 */
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Getter
@Setter
@Entity(name = "notifications")
@Table(name = "notifications")
public class Notification extends BaseEntity {

    /**
     * Domain event that requested this notification. Unique so a Kafka
     * redelivery cannot send the same e-mail twice.
     */
    @Column(name = "event_id", unique = true, length = 255)
    private String eventId;

    @Column(nullable = false)
    private String contact;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContactType contactType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationType notificationType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationStatus status;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Lob
    @Column(nullable = false)
    private String payload;

    @Column(nullable = false)
    private int retryCount = 0;

    @Column(length = 500)
    private String lastError;

    private LocalDateTime sentAt;
}