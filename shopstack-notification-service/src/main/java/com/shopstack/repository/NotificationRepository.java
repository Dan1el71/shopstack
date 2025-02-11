package com.shopstack.repository;

import com.shopstack.model.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Notifications' repository.
 */
@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /**
     * Finds the row created for a domain event, if any.
     *
     * @param eventId stable event id.
     * @return the notification row.
     */
    Optional<Notification> findFirstByEventId(String eventId);
}
