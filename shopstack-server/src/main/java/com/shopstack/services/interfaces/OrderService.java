package com.shopstack.services.interfaces;

import com.shopstack.model.dto.CheckoutRequestDTO;
import com.shopstack.model.dto.OrderWithPaymentDTO;
import com.shopstack.model.dto.PaginatedDTO;
import com.shopstack.model.dto.PromotionQuoteDTO;

/**
 * Interface for order service.
 */
public interface OrderService {
    /**
     * Places a new order from the authenticated user's cart.
     *
     * @param request        is the checkout request.
     * @param idempotencyKey is the client key used to deduplicate retries.
     *
     * @return the new or previously created order's ID.
     */
    Long placeOrder(final CheckoutRequestDTO request, final String idempotencyKey);

    /**
     * Quotes a coupon against the authenticated user's persisted cart.
     *
     * @param code coupon code.
     * @return the discount and payable total; checkout recalculates them.
     */
    PromotionQuoteDTO quotePromotion(String code);

    /**
     * Cancels an unpaid order and releases its stock reservation.
     *
     * @param orderId is the order's ID.
     */
    void cancelOrder(final Long orderId);

    /**
     * Gets all orders for the current user with their payment information.
     *
     * @param page page number
     * @param size page size
     * @return paginated orders with payments.
     */
    PaginatedDTO<OrderWithPaymentDTO> getUserOrders(int page, int size);

    /**
     * Returns one order with its latest payment for the authenticated owner.
     *
     * @param orderId order id.
     * @return order and latest payment.
     */
    OrderWithPaymentDTO getOrder(Long orderId);
}
