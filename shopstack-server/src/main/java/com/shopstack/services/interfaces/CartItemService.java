package com.shopstack.services.interfaces;

import com.shopstack.model.CartItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;

/**
 * Interface for cart item service.
 */
public interface CartItemService {

    /**
     * Deletes a cart item.
     *
     * @param id is the cart item's id.
     */
    void deleteCartItem(final Long id);

    /**
     * Changes the quantity of a cart item.
     *
     * @param id       is the cart item's id.
     * @param quantity is the cart item's quantity.
     */
    void changeQuantity(final Long id, final Integer quantity);

    /**
     * Returns a cart item.
     *
     * @param id is the cart item's id.
     * @return <code>CartItem</code>
     */
    CartItem getCartItem(final Long id);

    /**
     * Returns all the cart items.
     *
     * @param username is the user's username.
     * @param pageable is the page object.
     *
     * @return <code>List of CartItem</code>
     */
     Page<CartItem> getCartItems(String username, Pageable pageable);

    /**
     * Calculates the total cart price.
     *
     * @param username is the user whose cart to use.
     *
     * @return the total cart price.
     */
     BigDecimal getTotalCartPrice(String username);

    /**
     * Saves cart item.
     *
     * @param cartItem is the cart item.
     */
    void save(final CartItem cartItem);
}
