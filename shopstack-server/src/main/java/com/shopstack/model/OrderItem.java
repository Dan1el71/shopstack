package com.shopstack.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.shopstack.model.base.BaseEntity;
import com.shopstack.utils.Currency;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Line of an order. Product name, unit price, tax and currency are snapshotted at
 * checkout time so later catalogue changes never rewrite an order.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity(name = "order_items")
@Table(name = "order_items", indexes = {
        @Index(name = "idx_order_items_order", columnList = "order_id"),
        @Index(name = "idx_order_items_product", columnList = "product_id")
})
public class OrderItem extends BaseEntity {

    /**
     * Parent order.
     */
    @JsonBackReference
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    /**
     * Product identifier at checkout time.
     */
    @Column(name = "product_id", nullable = false)
    private Long productId;

    /**
     * Product name at checkout time.
     */
    @Column(name = "product_name", nullable = false)
    private String productName;

    /**
     * Unit price at checkout time.
     */
    @Column(name = "unit_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    /**
     * Number of units.
     */
    @Column(nullable = false)
    private Integer quantity;

    /**
     * Tax for this line.
     */
    @Column(name = "tax_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    /**
     * Unit price times quantity, excluding tax.
     */
    @Column(name = "line_subtotal", nullable = false, precision = 19, scale = 2)
    private BigDecimal lineSubtotal;

    /**
     * Line subtotal plus line tax, minus the promotion allocated to this line.
     */
    @Column(name = "line_total", nullable = false, precision = 19, scale = 2)
    private BigDecimal lineTotal;

    /**
     * Promotion discount allocated to this line. Kept so returns refund the
     * amount the buyer actually paid for the returned units.
     */
    @Column(name = "discount_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    /**
     * ISO 4217 currency code of the snapshot.
     */
    @Column(nullable = false, length = 3)
    private String currency = Currency.EUR;
}
