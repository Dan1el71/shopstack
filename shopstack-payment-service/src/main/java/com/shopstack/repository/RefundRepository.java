package com.shopstack.repository;

import com.shopstack.model.Refund;
import com.shopstack.utils.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Refunds issued for return requests.
 */
@Repository
public interface RefundRepository extends JpaRepository<Refund, Long> {

    /**
     * Finds the refund created for a return.
     *
     * @param returnId core-service return id.
     * @return the refund, if any.
     */
    Optional<Refund> findByReturnId(Long returnId);

    /**
     * Locks one refund for the reconciliation transaction.
     *
     * @param refundId local refund id.
     * @return the refund, if any.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM refunds r WHERE r.id = :refundId")
    Optional<Refund> findByIdForUpdate(@Param("refundId") Long refundId);

    /**
     * Due pending refund ids. A null next attempt is treated as due so rows
     * created before V9 are reconciled too.
     *
     * @param status   refund status.
     * @param now      current time.
     * @param pageable batch limit.
     * @return refund ids, oldest due first.
     */
    @Query("SELECT r.id FROM refunds r WHERE r.status = :status "
            + "AND (r.nextAttemptAt IS NULL OR r.nextAttemptAt <= :now) "
            + "ORDER BY r.nextAttemptAt ASC, r.id ASC")
    List<Long> findDueIds(@Param("status") PaymentStatus status,
                          @Param("now") LocalDateTime now,
                          Pageable pageable);

    /**
     * Number of refunds currently waiting for Stripe reconciliation.
     *
     * @param status refund status.
     * @return pending refunds.
     */
    long countByStatus(PaymentStatus status);

    /**
     * Creation time of the oldest refund in a status, used by the alerting gauge.
     *
     * @param status refund status.
     * @return oldest creation time or null.
     */
    @Query("SELECT MIN(r.createdAt) FROM refunds r WHERE r.status = :status")
    LocalDateTime findOldestCreatedAtByStatus(@Param("status") PaymentStatus status);
}
