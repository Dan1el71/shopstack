package com.shopstack.services;

import com.shopstack.security.CurrentUser;

import com.shopstack.model.Cart;
import com.shopstack.model.User;
import com.shopstack.repositories.CartItemRepository;
import com.shopstack.repositories.CartRepository;
import com.shopstack.services.interfaces.CartService;
import com.shopstack.services.interfaces.UserService;
import jakarta.transaction.Transactional;
import lombok.AllArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Implementation for cart service.
 */
@Service
@AllArgsConstructor
public class CartServiceImpl implements CartService {

    /**
     * Cart repository.
     */
    private final CartRepository cartRepository;

    /**
     * Cart item repository.
     */
    private final CartItemRepository cartItemRepository;

    /**
     * User service.
     */
    private final UserService userService;

    /**
     * Clears the current user's cart.
     */
    @Override
    @Transactional
    public void clearCart() {
        UserDetails userDetails = CurrentUser.require();
        User user = userService.getByUsername(userDetails.getUsername());

        cartItemRepository.deleteByCartId(user.getCart().getId());
    }

    /**
     * Returns the cart.
     *
     * @param id is the cart's id.
     * @return <code>Optional of Cart</code>.
     */
    @Override
    public Optional<Cart> getCart(Long id) {
        return cartRepository.findById(id);
    }

    /**
     * Saves a cart.
     *
     * @param cart is the cart to save.
     */
    @Override
    public void save(Cart cart) {
        cartRepository.save(cart);
    }
}
