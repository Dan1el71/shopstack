package com.shopstack.model.dto;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Cart item DTO.
 */
@Getter
@Setter
public class CartItemDTO {

    /**
     * Cart item's ID.
     */
    private Long id;

    /**
     * Product's id.
     */
    private Long productId;

    /**
     * Cart Item's name.
     */
    @NotNull(message = "name_is_required")
    @NotBlank(message = "name_is_required")
    // NOSONAR: The wrapper is required. Different error messages.
    @Size(min = 4, max = 255, message = "name_invalid_length")
    private String name;

    /**
     * Cart Item's price.
     */
    @NotNull(message = "price_is_required")
    @DecimalMin(value = "0.01", message = "price_value_error")
    private BigDecimal price;

    /**
     * Cart's id.
     */
    private Long cartId;

    /**
     * Quantity.
     */
    @NotNull(message = "quantity_is_required")
    @Min(value = 1L, message = "quantity_value_error")
    private Integer quantity;
}
