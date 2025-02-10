package com.shopstack.model.stripe;

/**
 * Minimal Stripe refund response used by the refund service.
 */
public class StripeRefundResult {

    private final String refundId;
    private final String status;

    /**
     * Creates a result.
     *
     * @param refundId Stripe refund id.
     * @param status   Stripe refund status.
     */
    public StripeRefundResult(String refundId, String status) {
        this.refundId = refundId;
        this.status = status;
    }

    public String getRefundId() {
        return refundId;
    }

    public String getStatus() {
        return status;
    }
}
