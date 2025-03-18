package com.shopstack.service;

import com.shopstack.repository.RefundRepository;
import com.shopstack.utils.PaymentStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Periodic refund reconciliation. It runs on every payment-service instance;
 * the row lock in {@link RefundReconciliationService} guarantees one Stripe
 * attempt per refund at a time. Disable with
 * {@code app.refunds.reconcile.enabled=false}.
 */
@Component
@ConditionalOnProperty(name = "app.refunds.reconcile.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class RefundReconciliationScheduler {

    private final RefundRepository refundRepository;
    private final RefundReconciliationService reconciliationService;
    private final int batchSize;

    /**
     * Constructor.
     *
     * @param refundRepository       refund repository.
     * @param reconciliationService  per-refund transaction.
     * @param batchSize              maximum refunds handled per run.
     */
    public RefundReconciliationScheduler(RefundRepository refundRepository,
                                         RefundReconciliationService reconciliationService,
                                         @Value("${app.refunds.reconcile.batch-size:50}") int batchSize) {
        this.refundRepository = refundRepository;
        this.reconciliationService = reconciliationService;
        this.batchSize = batchSize;
    }

    /**
     * Runs one reconciliation pass.
     */
    @Scheduled(fixedDelayString = "${app.refunds.reconcile.interval-ms:60000}")
    public void reconcile() {
        List<Long> due = refundRepository.findDueIds(
                PaymentStatus.PENDING, LocalDateTime.now(), PageRequest.of(0, batchSize));
        for (Long refundId : due) {
            try {
                reconciliationService.reconcile(refundId);
            } catch (RuntimeException exception) {
                log.error("Could not reconcile refund {}; it will be retried", refundId, exception);
            }
        }
    }
}
