package com.shopstack.services;

import com.shopstack.exceptions.InsufficientStockException;
import com.shopstack.model.Order;
import com.shopstack.model.OrderItem;
import com.shopstack.model.Product;
import com.shopstack.repositories.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reserves and releases the stock held by an order.
 *
 * <p>Checkout reserves stock while the order is {@code CREATED}. If the payment
 * fails or the order is cancelled the reservation is released; a later payment
 * retry reserves it again. Both operations lock products in id order and are
 * idempotent through {@link Order#getStockRestoredAt()}.</p>
 */
@Service
@RequiredArgsConstructor
public class OrderStockService {

    /**
     * Product repository.
     */
    private final ProductRepository productRepository;

    /**
     * Returns the reserved units to the catalogue. Safe to call more than once.
     *
     * @param order order whose stock must be released.
     */
    public void release(Order order) {
        if (order == null || order.getStockRestoredAt() != null) {
            return;
        }

        for (Map.Entry<Long, Integer> entry : orderedQuantities(order).entrySet()) {
            Product product = productRepository.findByIdForUpdate(entry.getKey()).orElse(null);
            if (product != null) {
                product.setStock(product.getStock() + entry.getValue());
            }
        }
        order.setStockRestoredAt(LocalDateTime.now());
    }

    /**
     * Takes the order's units from the catalogue again after a released
     * reservation, for example when the buyer retries a failed payment.
     *
     * @param order order whose stock must be reserved.
     * @throws InsufficientStockException when the catalogue no longer has enough units.
     */
    public void reserve(Order order) {
        if (order == null || order.getStockRestoredAt() == null) {
            return;
        }

        for (Map.Entry<Long, Integer> entry : orderedQuantities(order).entrySet()) {
            Product product = productRepository.findByIdForUpdate(entry.getKey())
                    .orElseThrow(() -> new InsufficientStockException("insufficient_stock"));
            if (product.getStock() < entry.getValue()) {
                throw new InsufficientStockException("insufficient_stock");
            }
            product.setStock(product.getStock() - entry.getValue());
        }
        order.setStockRestoredAt(null);
    }

    /**
     * Aggregates the order lines per product and sorts them to keep the product
     * lock order deterministic.
     */
    private Map<Long, Integer> orderedQuantities(Order order) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        if (order.getItems() == null) {
            return quantities;
        }
        for (OrderItem item : order.getItems()) {
            if (item.getProductId() != null && item.getQuantity() != null) {
                quantities.merge(item.getProductId(), item.getQuantity(), Integer::sum);
            }
        }
        return new TreeMap<>(quantities);
    }
}
