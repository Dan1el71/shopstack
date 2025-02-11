package com.shopstack.repository;

import com.shopstack.model.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Notifications' repository.
 */
@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {
}
