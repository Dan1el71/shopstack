package com.shopstack.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import com.shopstack.exceptions.InvalidOrderStatusTransitionException;
import com.shopstack.model.base.BaseEntity;
import com.shopstack.utils.Currency;
import com.shopstack.utils.OrderStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * JPA Entity for order. All monetary values are computed by the server and
 * persisted with their currency so historical orders never change meaning.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity(name = "orders")
@Table(name = "orders")
public class Order extends BaseEntity {
    /**
     * Order's user.
     */
    @JsonBackReference
    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    /**
     * Sum of the line totals, excluding tax.
     */
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal subtotalAmount = BigDecimal.ZERO;

    /**
     * Total tax for the order.
     */
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    /**
     * Total amount of the order to be paid.
     */
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal totalAmount;

    /**
     * ISO 4217 currency code. Shopstack uses EUR end to end.
     */
    @Column(nullable = false, length = 3)
    private String currency = Currency.EUR;

    /**
     * Order's status.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;

    /**
     * Immutable snapshots of the products bought in this order.
     */
    @JsonManagedReference
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    /**
     * Optimistic locking version.
     */
    @Version
    @Column(nullable = false)
    private Long version;

    /**
     * Adds a line to the order and keeps both sides of the association in sync.
     *
     * @param item line to add.
     */
    public void addItem(OrderItem item) {
        item.setOrder(this);
        this.items.add(item);
    }

    /**
     * Moves the order to a new status.
     *
     * @param next target status.
     * @throws InvalidOrderStatusTransitionException when the transition is not allowed.
     */
    public void transitionTo(OrderStatus next) {
        if (next == null || !this.status.canTransitionTo(next)) {
            throw new InvalidOrderStatusTransitionException("invalid_order_status_transition");
        }
        this.status = next;
    }
}
