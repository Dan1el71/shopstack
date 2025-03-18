package com.shopstack.services;

import com.shopstack.exceptions.InsufficientStockException;
import com.shopstack.model.Order;
import com.shopstack.model.OrderItem;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the stock reservation lifecycle.
 */
@ExtendWith(MockitoExtension.class)
class OrderStockServiceTest {

    @Mock
    private ProductRepository productRepository;

    private OrderStockService stockService;
    private Product product;
    private Order order;

    @BeforeEach
    void setUp() {
        stockService = new OrderStockService(productRepository);

        product = new Product();
        product.setId(5L);
        product.setName("Phone");
        product.setStock(3);

        OrderItem item = new OrderItem();
        item.setProductId(5L);
        item.setProductName("Phone");
        item.setQuantity(2);

        order = new Order();
        order.setId(10L);
        order.addItem(item);
    }

    @Test
    void releaseReturnsUnitsAndIsIdempotent() {
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));

        stockService.release(order);
        stockService.release(order);

        assertEquals(5, product.getStock());
        assertNotNull(order.getStockRestoredAt());
    }

    @Test
    void reserveTakesUnitsAgainAfterAFailedPayment() {
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        stockService.release(order);

        stockService.reserve(order);

        assertEquals(3, product.getStock());
        assertNull(order.getStockRestoredAt());
    }

    @Test
    void reserveRejectsWhenThereIsNoStockLeft() {
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        stockService.release(order);
        product.setStock(1);

        assertThrows(InsufficientStockException.class, () -> stockService.reserve(order));
    }
}
