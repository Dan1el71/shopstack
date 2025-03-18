package com.shopstack.repositories;

import com.shopstack.model.Order;
import com.shopstack.utils.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Orders' repository.
 */
@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM orders o WHERE o.id = :orderId")
    Optional<Order> findByIdForUpdate(@Param("orderId") Long orderId);

    /**
     * Looks up the order created by a client idempotency key for one user.
     *
     * @param userId         owner id.
     * @param idempotencyKey client-supplied key.
     * @return the existing order, if any.
     */
    Optional<Order> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    /**
     * Find all orders for a specific user with pagination.
     *
     * @param userId the user's ID
     * @param pageable pagination information
     * @return page of orders
     */
    Page<Order> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    /**
     * Ids of orders that have stayed unpaid past the expiry cutoff. Only ids are
     * selected so the sweep does not load items for orders it may skip after the
     * per-order lock.
     *
     * @param statuses pre-payment statuses eligible for expiry.
     * @param cutoff   orders created before this instant are stale.
     * @param pageable batch limit/order.
     * @return stale order ids, oldest first.
     */
    @Query("SELECT o.id FROM orders o WHERE o.status IN :statuses "
            + "AND o.createdAt < :cutoff ORDER BY o.createdAt ASC")
    List<Long> findIdsByStatusInAndCreatedAtBefore(@Param("statuses") Collection<OrderStatus> statuses,
                                                    @Param("cutoff") LocalDateTime cutoff,
                                                    Pageable pageable);

    /**
     * Counts stale unpaid orders for the observability gauge.
     *
     * @param statuses pre-payment statuses eligible for expiry.
     * @param cutoff   orders created before this instant are stale.
     * @return number of stale orders.
     */
    long countByStatusInAndCreatedAtBefore(Collection<OrderStatus> statuses, LocalDateTime cutoff);
}
