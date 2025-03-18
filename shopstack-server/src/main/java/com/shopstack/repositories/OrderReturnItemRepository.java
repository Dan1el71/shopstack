package com.shopstack.repositories;

import com.shopstack.model.OrderReturnItem;
import com.shopstack.utils.ReturnStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;

/**
 * Returned lines.
 */
@Repository
public interface OrderReturnItemRepository extends JpaRepository<OrderReturnItem, Long> {

    /**
     * Sums quantities already committed to non-rejected returns for one order line.
     *
     * @param orderId     order id.
     * @param orderItemId order line id.
     * @param statuses    statuses that still reserve returned quantity.
     * @return committed quantity.
     */
    @Query("""
            SELECT COALESCE(SUM(ri.quantity), 0) FROM order_return_items ri
             WHERE ri.orderReturn.order.id = :orderId
               AND ri.orderItemId = :orderItemId
               AND ri.orderReturn.status IN :statuses
            """)
    long sumCommittedQuantity(@Param("orderId") Long orderId,
                              @Param("orderItemId") Long orderItemId,
                              @Param("statuses") Collection<ReturnStatus> statuses);
}
