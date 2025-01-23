package com.shopstack.scheduling;

import com.shopstack.repositories.OrderRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Periodic sweep that cancels unpaid orders and releases their stock.
 *
 * <p>It runs in every core instance. The per-order pessimistic lock and the
 * status re-check make a shared database safe: only one instance can transition
 * a given order, and the others skip it. Disable it with
 * {@code app.orders.expiry.enabled=false}.</p>
 */
@Component
@ConditionalOnProperty(name = "app.orders.expiry.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class OrderExpiryScheduler {

    private final OrderRepository orderRepository;
    private final OrderExpiryService orderExpiryService;
    private final OrderExpiryMetrics metrics;
    private final Duration timeout;
    private final int batchSize;

    /**
     * Constructor.
     *
     * @param orderRepository   order repository.
     * @param orderExpiryService per-order expiry transaction.
     * @param metrics           expiry metrics.
     * @param timeout           age after which an unpaid order expires.
     * @param batchSize         maximum orders handled per run.
     */
    public OrderExpiryScheduler(OrderRepository orderRepository,
                                OrderExpiryService orderExpiryService,
                                OrderExpiryMetrics metrics,
                                @Value("${app.orders.expiry.timeout:PT15M}") Duration timeout,
                                @Value("${app.orders.expiry.batch-size:100}") int batchSize) {
        this.orderRepository = orderRepository;
        this.orderExpiryService = orderExpiryService;
        this.metrics = metrics;
        this.timeout = timeout;
        this.batchSize = batchSize;
    }

    /**
     * Runs one sweep. The next run starts after this method returns.
     */
    @Scheduled(fixedDelayString = "${app.orders.expiry.interval-ms:60000}")
    public void sweep() {
        LocalDateTime cutoff = LocalDateTime.now().minus(timeout);
        List<Long> candidates = orderRepository.findIdsByStatusInAndCreatedAtBefore(
                OrderExpiryService.EXPIRABLE_STATUSES, cutoff, PageRequest.of(0, batchSize));
        for (Long orderId : candidates) {
            try {
                orderExpiryService.expireOrder(orderId, cutoff);
            } catch (RuntimeException exception) {
                metrics.recordFailure();
                log.error("Could not expire order {}; it will be retried", orderId, exception);
            }
        }
    }
}
