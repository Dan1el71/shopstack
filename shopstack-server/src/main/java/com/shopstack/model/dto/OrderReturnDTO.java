package com.shopstack.model.dto;

import com.shopstack.utils.ReturnStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Return request representation returned to customers, sellers and admins.
 */
@Data
public class OrderReturnDTO {

    /**
     * Return id.
     */
    private Long returnId;

    /**
     * Order id.
     */
    private Long orderId;

    /**
     * Current return status.
     */
    private ReturnStatus status;

    /**
     * Customer-provided reason.
     */
    private String reason;

    /**
     * Refund amount computed by the server.
     */
    private BigDecimal refundAmount;

    /**
     * ISO 4217 currency.
     */
    private String currency;

    /**
     * Request timestamp.
     */
    private Instant createdAt;

    /**
     * When the refund was confirmed, if it was.
     */
    private Instant refundedAt;

    /**
     * Last refund failure, if any.
     */
    private String refundError;

    /**
     * Returned lines.
     */
    private List<Item> items = new ArrayList<>();

    /**
     * Returned line details.
     */
    @Data
    public static class Item {

        /**
         * Original order line id.
         */
        private Long orderItemId;

        /**
         * Product id.
         */
        private Long productId;

        /**
         * Returned quantity.
         */
        private Integer quantity;

        /**
         * Refund for the line.
         */
        private BigDecimal refundAmount;
    }
}
