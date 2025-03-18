package com.shopstack.services;

import com.shopstack.model.OrderReturn;
import com.shopstack.model.OrderReturnItem;
import com.shopstack.model.Product;
import com.shopstack.repositories.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Restores returned units to the catalogue when a return is approved.
 *
 * <p>Products are locked in id order and the operation is idempotent through
 * {@link OrderReturn#getStockRestoredAt()}, so a duplicate approval or a retried
 * transaction cannot add the same units twice.</p>
 */
@Service
@RequiredArgsConstructor
public class ReturnStockService {

    private final ProductRepository productRepository;

    /**
     * Adds the returned quantities back to stock.
     *
     * @param orderReturn approved return.
     */
    public void restore(OrderReturn orderReturn) {
        if (orderReturn == null || orderReturn.getStockRestoredAt() != null) {
            return;
        }

        for (Map.Entry<Long, Integer> entry : returnedQuantities(orderReturn).entrySet()) {
            Product product = productRepository.findByIdForUpdate(entry.getKey()).orElse(null);
            if (product != null) {
                product.setStock(product.getStock() + entry.getValue());
            }
        }
        orderReturn.setStockRestoredAt(LocalDateTime.now());
    }

    /**
     * Aggregates returned quantities per product in deterministic lock order.
     */
    private Map<Long, Integer> returnedQuantities(OrderReturn orderReturn) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        if (orderReturn.getItems() == null) {
            return quantities;
        }
        for (OrderReturnItem item : orderReturn.getItems()) {
            if (item.getProductId() != null && item.getQuantity() != null) {
                quantities.merge(item.getProductId(), item.getQuantity(), Integer::sum);
            }
        }
        return new TreeMap<>(quantities);
    }
}
