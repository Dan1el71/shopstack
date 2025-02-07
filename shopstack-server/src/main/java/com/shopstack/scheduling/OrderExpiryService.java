package com.shopstack.scheduling;

import com.shopstack.model.Order;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.services.OrderStockService;
import com.shopstack.utils.OrderStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * Cancels unpaid orders and releases their stock reservation.
 *
 * <p>Each order is locked and re-checked inside its own transaction. Deleting a
 * stale order from the sweep therefore cannot race a payment result that has
 * just marked it paid: whichever transaction wins, the other sees the final
 * status. A late successful charge for an expired order still follows the
 * existing operator-refund path in the payment listener.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrderExpiryService {

    /**
     * Statuses that hold stock but have not been paid.
     */
    public static final Set<OrderStatus> EXPIRABLE_STATUSES =
            Set.of(OrderStatus.CREATED, OrderStatus.PAYMENT_PENDING);

    private final OrderRepository orderRepository;
    private final OrderStockService orderStockService;
    private final OrderExpiryMetrics metrics;

    /**
     * Expires one order when it is still unpaid and older than the cutoff.
     *
     * @param orderId order id.
     * @param cutoff  orders created before this instant are stale.
     * @return true when the order was cancelled.
     */
    @Transactional
    public boolean expireOrder(Long orderId, LocalDateTime cutoff) {
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null
                || !EXPIRABLE_STATUSES.contains(order.getStatus())
                || order.getCreatedAt() == null
                || !order.getCreatedAt().isBefore(cutoff)) {
            return false;
        }

        order.transitionTo(OrderStatus.CANCELLED);
        orderStockService.release(order);
        orderRepository.save(order);
        metrics.recordExpired();
        log.info("Expired unpaid order {} after timeout", orderId);
        return true;
    }
}
