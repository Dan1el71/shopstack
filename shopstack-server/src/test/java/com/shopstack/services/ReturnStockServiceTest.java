package com.shopstack.services;

import com.shopstack.model.OrderReturn;
import com.shopstack.model.OrderReturnItem;
import com.shopstack.model.Product;
import com.shopstack.repositories.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.when;

/**
 * Restoring returned units must be idempotent, like the order release path.
 */
@ExtendWith(MockitoExtension.class)
class ReturnStockServiceTest {

    @Mock
    private ProductRepository productRepository;

    private ReturnStockService returnStockService;
    private Product product;
    private OrderReturn orderReturn;

    @BeforeEach
    void setUp() {
        returnStockService = new ReturnStockService(productRepository);

        product = new Product();
        product.setId(5L);
        product.setStock(8);

        OrderReturnItem item = new OrderReturnItem();
        item.setProductId(5L);
        item.setOrderItemId(10L);
        item.setQuantity(2);

        orderReturn = new OrderReturn();
        orderReturn.addItem(item);
    }

    @Test
    void restoresUnitsOnce() {
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));

        returnStockService.restore(orderReturn);
        returnStockService.restore(orderReturn);

        assertEquals(10, product.getStock());
        assertNotNull(orderReturn.getStockRestoredAt());
    }
}
