package com.shopstack.services;

import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.model.Cart;
import com.shopstack.model.CartItem;
import com.shopstack.model.User;
import com.shopstack.repositories.CartItemRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Quantity changes are validated in the service, not only in the controller: a
 * zero or negative quantity would corrupt the cart and the checkout totals.
 */
@ExtendWith(MockitoExtension.class)
class CartItemServiceImplTest {

    @Mock
    private CartItemRepository cartItemRepository;

    private CartItemServiceImpl service;
    private CartItem cartItem;

    @BeforeEach
    void setUp() {
        service = new CartItemServiceImpl(cartItemRepository);
        SecurityContextHolder.clearContext();

        User user = new User();
        user.setId(1L);
        user.setUsername("buyer");

        Cart cart = new Cart();
        cart.setId(2L);
        cart.setUser(user);

        cartItem = new CartItem();
        cartItem.setId(3L);
        cartItem.setQuantity(2);
        cartItem.setCart(cart);
        cartItem.setName("Phone");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsZeroQuantity() {
        authenticate("buyer");
        when(cartItemRepository.findById(3L)).thenReturn(Optional.of(cartItem));

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> service.changeQuantity(3L, 0));

        assertEquals("quantity_value_error", exception.getMessage());
        assertEquals(2, cartItem.getQuantity());
        verify(cartItemRepository, never()).save(cartItem);
    }

    @Test
    void rejectsNegativeQuantity() {
        authenticate("buyer");
        when(cartItemRepository.findById(3L)).thenReturn(Optional.of(cartItem));

        assertThrows(InvalidInputException.class, () -> service.changeQuantity(3L, -5));

        assertEquals(2, cartItem.getQuantity());
        verify(cartItemRepository, never()).save(cartItem);
    }

    @Test
    void acceptsPositiveQuantity() {
        authenticate("buyer");
        when(cartItemRepository.findById(3L)).thenReturn(Optional.of(cartItem));

        service.changeQuantity(3L, 7);

        assertEquals(7, cartItem.getQuantity());
        verify(cartItemRepository).save(cartItem);
    }

    @Test
    void anotherUserCannotChangeTheQuantity() {
        authenticate("intruder");
        when(cartItemRepository.findById(3L)).thenReturn(Optional.of(cartItem));

        assertThrows(AccessDeniedException.class, () -> service.changeQuantity(3L, 5));

        assertEquals(2, cartItem.getQuantity());
        verify(cartItemRepository, never()).save(cartItem);
    }

    private void authenticate(String username) {
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                username, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
