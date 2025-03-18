package com.shopstack.services.interfaces;

import com.shopstack.model.dto.CheckoutRequestDTO;
import com.shopstack.model.dto.OrderWithPaymentDTO;
import com.shopstack.model.dto.PaginatedDTO;

/**
 * Interface for order service.
 */
public interface OrderService {
    /**
     * Places a new order from the authenticated user's cart.
     *
     * @param request is the checkout request.
     *
     * @return the new order's ID.
     */
    Long placeOrder(final CheckoutRequestDTO request);

    /**
     * Gets all orders for the current user with their payment information.
     *
     * @param page page number
     * @param size page size
     * @return paginated orders with payments.
     */
    PaginatedDTO<OrderWithPaymentDTO> getUserOrders(int page, int size);
}
