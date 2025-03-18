package com.shopstack.scheduling;

import com.shopstack.repositories.OrderRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Metrics for the unpaid-order expiry sweep. The gauge queries the table at
 * scrape time so a backlog is visible even before the next scheduler run.
 */
@Component
public class OrderExpiryMetrics {

    private final Counter expired;
    private final Counter failures;

    /**
     * Registers the counters and the stale-order gauge.
     *
     * @param registry          Micrometer registry.
     * @param orderRepository   order repository.
     * @param timeout           configured expiry timeout.
     */
    public OrderExpiryMetrics(MeterRegistry registry, OrderRepository orderRepository,
                              @Value("${app.orders.expiry.timeout:PT15M}") Duration timeout) {
        this.expired = Counter.builder("shopstack.orders.expired")
                .description("Unpaid orders cancelled by the expiry sweep")
                .register(registry);
        this.failures = Counter.builder("shopstack.orders.expiry.failed")
                .description("Orders the expiry sweep could not process")
                .register(registry);
        Gauge.builder("shopstack.orders.stale", orderRepository,
                        source -> source.countByStatusInAndCreatedAtBefore(
                                OrderExpiryService.EXPIRABLE_STATUSES,
                                LocalDateTime.now().minus(timeout)))
                .description("Unpaid orders older than the expiry timeout")
                .register(registry);
    }

    /**
     * Records one successful expiry.
     */
    public void recordExpired() {
        expired.increment();
    }

    /**
     * Records one order that failed to expire.
     */
    public void recordFailure() {
        failures.increment();
    }
}
