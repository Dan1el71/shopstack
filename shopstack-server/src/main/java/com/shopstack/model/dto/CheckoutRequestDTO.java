package com.shopstack.model.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Checkout request. Amounts and status are deliberately absent: the server loads
 * the authenticated user's cart and recalculates every value.
 */
@Getter
@Setter
public class CheckoutRequestDTO {

    /**
     * Optional client view of the cart. When present it must match the persisted
     * cart; only product ids and quantities are trusted as a selection, never prices.
     */
    @Valid
    private List<Item> items = new ArrayList<>();

    /**
     * Optional coupon code. The server validates it again against the persisted
     * cart and never trusts a client-side discount amount.
     */
    @Size(max = 64, message = "promotion_code_invalid")
    private String promotionCode;

    /**
     * A requested line.
     */
    @Getter
    @Setter
    public static class Item {

        /**
         * Product identifier.
         */
        @NotNull(message = "product_is_required")
        private Long productId;

        /**
         * Requested quantity.
         */
        @NotNull(message = "quantity_is_required")
        @Min(value = 1, message = "quantity_value_error")
        private Integer quantity;
    }
}
