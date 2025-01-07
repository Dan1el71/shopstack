package com.shopstack.repositories;

import com.shopstack.model.OrderReturn;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Return requests.
 */
@Repository
public interface OrderReturnRepository extends JpaRepository<OrderReturn, Long> {

    /**
     * Locks a return for an approval/rejection decision.
     *
     * @param id return id.
     * @return the locked return, if it exists.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM order_returns r WHERE r.id = :id")
    Optional<OrderReturn> findByIdForUpdate(@Param("id") Long id);

    /**
     * Customer's returns, newest first.
     *
     * @param userId   customer id.
     * @param pageable pagination.
     * @return page of returns.
     */
    Page<OrderReturn> findByRequestedByIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    /**
     * Returns that contain at least one product owned by the seller.
     *
     * @param sellerId seller user id.
     * @param pageable pagination.
     * @return page of returns.
     */
    @Query(value = """
            SELECT DISTINCT r.* FROM order_returns r
              JOIN order_return_items ri ON ri.return_id = r.id
              JOIN products p ON p.id = ri.product_id
             WHERE p.user_id = :sellerId
             ORDER BY r.created_at DESC
            """,
            countQuery = """
            SELECT COUNT(DISTINCT r.id) FROM order_returns r
              JOIN order_return_items ri ON ri.return_id = r.id
              JOIN products p ON p.id = ri.product_id
             WHERE p.user_id = :sellerId
            """,
            nativeQuery = true)
    Page<OrderReturn> findForSeller(@Param("sellerId") Long sellerId, Pageable pageable);
}
