package com.shopstack.service;

import com.shopstack.repository.RefundRepository;
import com.shopstack.utils.PaymentStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Metrics for pending refunds. The gauges query MySQL at scrape time, so a
 * stuck reconciliation job or an exhausted Stripe retry is visible before a
 * customer asks where their money is.
 */
@Component
public class RefundReconciliationMetrics {

    /**
     * Counter tag values.
     */
    public static final String OUTCOME_SUCCEEDED = "succeeded";
    public static final String OUTCOME_PENDING = "pending";
    public static final String OUTCOME_FAILED = "failed";
    public static final String OUTCOME_EXHAUSTED = "exhausted";

    private final MeterRegistry registry;

    /**
     * Registers the gauges and the reconciliation counter.
     *
     * @param registry         Micrometer registry.
     * @param refundRepository refund repository.
     */
    public RefundReconciliationMetrics(MeterRegistry registry, RefundRepository refundRepository) {
        this.registry = registry;

        Gauge.builder("shopstack.refunds.pending", refundRepository,
                        source -> source.countByStatus(PaymentStatus.PENDING))
                .description("Refunds waiting for a Stripe outcome")
                .register(registry);

        Gauge.builder("shopstack.refunds.oldest_pending_seconds", refundRepository,
                        source -> oldestPendingSeconds(
                                source.findOldestCreatedAtByStatus(PaymentStatus.PENDING)))
                .description("Age in seconds of the oldest pending refund")
                .register(registry);
    }

    /**
     * Records one reconciliation outcome.
     *
     * @param outcome succeeded, pending, failed or exhausted.
     */
    public void record(String outcome) {
        registry.counter("shopstack.refunds.reconciliation.attempts", "outcome", outcome)
                .increment();
    }

    private static double oldestPendingSeconds(LocalDateTime oldest) {
        if (oldest == null) {
            return 0D;
        }
        return Math.max(0L, Duration.between(oldest, LocalDateTime.now()).getSeconds());
    }
}
