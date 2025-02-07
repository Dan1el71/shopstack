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
     * Returns whose every product belongs to the seller. Mixed returns are
     * deliberately excluded: a seller cannot see other sellers' lines, and the
     * decision endpoint requires ownership of every product.
     *
     * @param sellerId seller user id.
     * @param pageable pagination.
     * @return page of returns.
     */
    @Query(value = """
            SELECT r.* FROM order_returns r
             WHERE EXISTS (
                     SELECT 1 FROM order_return_items ri
                       JOIN products p ON p.id = ri.product_id
                      WHERE ri.return_id = r.id AND p.user_id = :sellerId)
               AND NOT EXISTS (
                     SELECT 1 FROM order_return_items ri
                       JOIN products p ON p.id = ri.product_id
                      WHERE ri.return_id = r.id
                        AND (p.user_id IS NULL OR p.user_id <> :sellerId))
             ORDER BY r.created_at DESC
            """,
            countQuery = """
            SELECT COUNT(*) FROM order_returns r
             WHERE EXISTS (
                     SELECT 1 FROM order_return_items ri
                       JOIN products p ON p.id = ri.product_id
                      WHERE ri.return_id = r.id AND p.user_id = :sellerId)
               AND NOT EXISTS (
                     SELECT 1 FROM order_return_items ri
                       JOIN products p ON p.id = ri.product_id
                      WHERE ri.return_id = r.id
                        AND (p.user_id IS NULL OR p.user_id <> :sellerId))
            """,
            nativeQuery = true)
    Page<OrderReturn> findForSeller(@Param("sellerId") Long sellerId, Pageable pageable);
}
