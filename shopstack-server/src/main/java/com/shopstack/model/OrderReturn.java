package com.shopstack.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import com.shopstack.exceptions.InvalidOrderStatusTransitionException;
import com.shopstack.model.base.BaseEntity;
import com.shopstack.utils.Currency;
import com.shopstack.utils.ReturnStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Customer return request for a paid order.
 *
 * <p>A return can cover the whole order or a subset of its lines and quantities.
 * Approval restores the returned units and enqueues a Stripe refund through the
 * transactional outbox; the return only becomes {@code REFUNDED} after the
 * payment service confirms it.</p>
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity(name = "order_returns")
@Table(name = "order_returns", indexes = {
        @Index(name = "idx_order_returns_order", columnList = "order_id"),
        @Index(name = "idx_order_returns_user", columnList = "user_id")
})
public class OrderReturn extends BaseEntity {

    /**
     * Order being returned.
     */
    @JsonBackReference
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    /**
     * Customer who opened the request.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User requestedBy;

    /**
     * Current status.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReturnStatus status;

    /**
     * Customer-provided reason.
     */
    @Column(nullable = false, length = 500)
    private String reason;

    /**
     * Money to refund, computed from the returned line totals.
     */
    @Column(name = "refund_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal refundAmount = BigDecimal.ZERO;

    /**
     * ISO 4217 currency of the order.
     */
    @Column(nullable = false, length = 3)
    private String currency = Currency.EUR;

    /**
     * When stock was returned to the catalogue. Makes restoration idempotent.
     */
    @Column(name = "stock_restored_at")
    private LocalDateTime stockRestoredAt;

    /**
     * When the payment service confirmed the Stripe refund.
     */
    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    /**
     * Last refund failure, kept for operators and the customer.
     */
    @Column(name = "refund_error", length = 1024)
    private String refundError;

    /**
     * Returned lines.
     */
    @JsonManagedReference
    @OneToMany(mappedBy = "orderReturn", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderReturnItem> items = new ArrayList<>();

    /**
     * Optimistic locking version.
     */
    @Version
    @Column(nullable = false)
    private Long version;

    /**
     * Adds a line and keeps both sides synchronized.
     *
     * @param item line to add.
     */
    public void addItem(OrderReturnItem item) {
        item.setOrderReturn(this);
        this.items.add(item);
    }

    /**
     * Moves the return to the next state.
     *
     * @param next target state.
     * @throws InvalidOrderStatusTransitionException when the transition is invalid.
     */
    public void transitionTo(ReturnStatus next) {
        if (next == null || !this.status.canTransitionTo(next)) {
            throw new InvalidOrderStatusTransitionException("invalid_return_status_transition");
        }
        this.status = next;
    }
}
