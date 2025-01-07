package com.shopstack.model.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Customer return request. The client chooses order lines and quantities; all
 * money is computed by the server from the persisted order snapshot.
 */
@Getter
@Setter
public class CreateReturnRequestDTO {

    /**
     * Order to return.
     */
    @NotNull(message = "order_is_required")
    private Long orderId;

    /**
     * Customer's reason.
     */
    @NotNull(message = "return_reason_is_required")
    @NotBlank(message = "return_reason_is_required")
    @Size(max = 500, message = "return_reason_invalid_length")
    private String reason;

    /**
     * Lines to return. An empty list is rejected; a total return lists every line.
     */
    @NotEmpty(message = "return_items_are_required")
    @Valid
    private List<Item> items = new ArrayList<>();

    /**
     * Requested line.
     */
    @Getter
    @Setter
    public static class Item {

        /**
         * Original order line id.
         */
        @NotNull(message = "order_item_is_required")
        private Long orderItemId;

        /**
         * Quantity to return.
         */
        @NotNull(message = "quantity_is_required")
        @Min(value = 1, message = "quantity_value_error")
        private Integer quantity;
    }
}
