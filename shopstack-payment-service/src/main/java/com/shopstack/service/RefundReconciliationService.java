package com.shopstack.service;

import com.shopstack.kafka.RefundResultProducer;
import com.shopstack.model.Payment;
import com.shopstack.model.Refund;
import com.shopstack.model.stripe.StripeRefundResult;
import com.shopstack.repository.PaymentRepository;
import com.shopstack.repository.RefundRepository;
import com.shopstack.utils.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Reconciles refunds left {@code PENDING} by an ambiguous Stripe response or a
 * pending Stripe refund.
 *
 * <p>Every retry reuses {@code return-refund-<returnId>} as the Stripe
 * idempotency key, so Stripe returns the original refund instead of issuing a
 * second one. Attempts use exponential backoff and stop after a configurable
 * maximum; the terminal failure is published so the return does not stay
 * {@code APPROVED} forever.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RefundReconciliationService {

    private final StripePaymentService stripePaymentService;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final RefundResultProducer resultProducer;
    private final RefundRetryPolicy retryPolicy;
    private final RefundReconciliationMetrics metrics;

    /**
     * Attempts to reconcile one pending refund.
     *
     * @param refundId local refund id.
     */
    @Transactional
    public void reconcile(Long refundId) {
        Refund refund = refundRepository.findByIdForUpdate(refundId).orElse(null);
        if (refund == null || refund.getStatus() != PaymentStatus.PENDING) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        if (retryPolicy.exhausted(refund.getAttempts())) {
            fail(refund, "refund_reconciliation_exhausted", now,
                    RefundReconciliationMetrics.OUTCOME_EXHAUSTED);
            return;
        }

        Payment payment = refund.getPaymentId() == null
                ? null
                : paymentRepository.findByPaymentId(refund.getPaymentId()).orElse(null);
        if (payment == null || payment.getStripePaymentId() == null) {
            fail(refund, "successful_payment_not_found", now,
                    RefundReconciliationMetrics.OUTCOME_FAILED);
            return;
        }

        refund.setAttempts(refund.getAttempts() + 1);
        refund.setLastAttemptAt(now);

        StripeRefundResult result;
        try {
            result = stripePaymentService.refund(
                    refund.getAmount(), refund.getCurrency(), payment.getStripePaymentId(),
                    "return-refund-" + refund.getReturnId(), refund.getReturnId());
        } catch (Exception exception) {
            if (RefundStatusMapper.isAmbiguous(exception)) {
                if (retryPolicy.exhausted(refund.getAttempts())) {
                    fail(refund, "refund_reconciliation_exhausted", now,
                            RefundReconciliationMetrics.OUTCOME_EXHAUSTED);
                } else {
                    scheduleRetry(refund, now, limit(exception.getMessage()));
                    metrics.record(RefundReconciliationMetrics.OUTCOME_PENDING);
                    log.warn("Refund {} is still ambiguous; retry scheduled after attempt {}",
                            refund.getReturnId(), refund.getAttempts(), exception);
                }
                return;
            }
            fail(refund, limit(exception.getMessage()), now,
                    RefundReconciliationMetrics.OUTCOME_FAILED);
            return;
        }

        PaymentStatus status = RefundStatusMapper.toPaymentStatus(result.getStatus());
        refund.setStripeRefundId(result.getRefundId());
        if (status == PaymentStatus.SUCCEEDED) {
            refund.setStatus(PaymentStatus.SUCCEEDED);
            refund.setErrorMessage(null);
            refund.setNextAttemptAt(null);
            refundRepository.save(refund);
            resultProducer.send(refund.getReturnId(), refund.getOrderId(),
                    PaymentStatus.SUCCEEDED, null);
            metrics.record(RefundReconciliationMetrics.OUTCOME_SUCCEEDED);
            log.info("Refund {} reconciled as SUCCEEDED", refund.getReturnId());
        } else if (status == PaymentStatus.PENDING) {
            if (retryPolicy.exhausted(refund.getAttempts())) {
                fail(refund, "refund_still_pending_at_stripe", now,
                        RefundReconciliationMetrics.OUTCOME_EXHAUSTED);
            } else {
                scheduleRetry(refund, now, "stripe_refund_pending");
                metrics.record(RefundReconciliationMetrics.OUTCOME_PENDING);
                log.info("Refund {} is still pending at Stripe; retry scheduled",
                        refund.getReturnId());
            }
        } else {
            refund.setStatus(PaymentStatus.FAILED);
            refund.setErrorMessage("stripe_refund_status:" + result.getStatus());
            refund.setNextAttemptAt(null);
            refundRepository.save(refund);
            resultProducer.send(refund.getReturnId(), refund.getOrderId(),
                    PaymentStatus.FAILED, refund.getErrorMessage());
            metrics.record(RefundReconciliationMetrics.OUTCOME_FAILED);
        }
    }

    private void scheduleRetry(Refund refund, LocalDateTime now, String reason) {
        refund.setStatus(PaymentStatus.PENDING);
        refund.setErrorMessage(reason);
        refund.setNextAttemptAt(retryPolicy.nextAttempt(refund.getAttempts(), now));
        refundRepository.save(refund);
    }

    private void fail(Refund refund, String reason, LocalDateTime now, String outcome) {
        refund.setStatus(PaymentStatus.FAILED);
        refund.setErrorMessage(reason);
        refund.setLastAttemptAt(now);
        refund.setNextAttemptAt(null);
        refundRepository.save(refund);
        resultProducer.send(refund.getReturnId(), refund.getOrderId(),
                PaymentStatus.FAILED, reason);
        metrics.record(outcome);
        log.error("Refund {} failed during reconciliation: {}", refund.getReturnId(), reason);
    }

    private String limit(String message) {
        if (message == null) {
            return "refund_failed";
        }
        return message.substring(0, Math.min(message.length(), 1000));
    }
}
