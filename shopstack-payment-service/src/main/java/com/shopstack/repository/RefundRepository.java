package com.shopstack.repository;

import com.shopstack.model.Refund;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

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
}
