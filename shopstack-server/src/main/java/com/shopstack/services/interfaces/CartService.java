package com.shopstack.services.interfaces;

import com.shopstack.model.Cart;

import java.util.Optional;

/**
 * Interface for cart service.
 */
public interface CartService {

    /**
     * Clears the current user's cart.
     */
    void clearCart();

    /**
     * Returns the cart.
     *
     * @param id is the cart's id.
     */
    Optional<Cart> getCart(final Long id);

    /**
     * Saves a cart.
     *
     * @param cart is the cart to save.
     */
    void save(final Cart cart);
}
