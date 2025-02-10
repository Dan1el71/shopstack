package com.shopstack.service;

import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.StripeException;
import com.shopstack.utils.PaymentStatus;

import java.net.SocketTimeoutException;

/**
 * Maps Stripe refund outcomes and identifies ambiguous failures.
 */
public final class RefundStatusMapper {

    private RefundStatusMapper() {
    }

    /**
     * Converts a Stripe refund status to the local payment status.
     *
     * @param stripeStatus Stripe refund status.
     * @return local status.
     */
    public static PaymentStatus toPaymentStatus(String stripeStatus) {
        if (stripeStatus == null) {
            return PaymentStatus.FAILED;
        }
        return switch (stripeStatus) {
            case "succeeded" -> PaymentStatus.SUCCEEDED;
            case "pending", "requires_action" -> PaymentStatus.PENDING;
            default -> PaymentStatus.FAILED;
        };
    }

    /**
     * Connection errors and timeouts may happen after Stripe accepted the
     * refund, so they must not be reported as a definitive failure.
     *
     * @param throwable failure to inspect, including its causes.
     * @return true when the outcome is ambiguous.
     */
    public static boolean isAmbiguous(Throwable throwable) {
        for (Throwable current = throwable; current != null; current = current.getCause()) {
            if (current instanceof ApiConnectionException || current instanceof SocketTimeoutException) {
                return true;
            }
            if (current instanceof StripeException stripeException
                    && "lock_timeout".equals(stripeException.getCode())) {
                return true;
            }
        }
        return false;
    }
}
