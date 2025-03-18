package com.shopstack.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.shopstack.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * One returned line. The order line and product ids are snapshotted so stock can
 * be restored even if the catalogue changes later.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity(name = "order_return_items")
@Table(name = "order_return_items",
        uniqueConstraints = @UniqueConstraint(name = "uk_return_item",
                columnNames = {"return_id", "order_item_id"}),
        indexes = {
                @Index(name = "idx_return_items_return", columnList = "return_id"),
                @Index(name = "idx_return_items_product", columnList = "product_id")
        })
public class OrderReturnItem extends BaseEntity {

    /**
     * Parent return.
     */
    @JsonBackReference
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "return_id", nullable = false)
    private OrderReturn orderReturn;

    /**
     * Original order line.
     */
    @Column(name = "order_item_id", nullable = false)
    private Long orderItemId;

    /**
     * Product whose stock is restored.
     */
    @Column(name = "product_id", nullable = false)
    private Long productId;

    /**
     * Returned quantity.
     */
    @Column(nullable = false)
    private Integer quantity;

    /**
     * Refund for this line, including its share of tax.
     */
    @Column(name = "refund_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal refundAmount;
}
