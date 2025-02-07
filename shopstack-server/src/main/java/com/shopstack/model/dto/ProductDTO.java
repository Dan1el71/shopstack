package com.shopstack.model.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.shopstack.model.Category;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.Set;

/**
 * Product DTO.
 */
@Getter
@Setter
@JsonPropertyOrder({"id", "name", "price", "stock", "categories"})
public class ProductDTO {

    /**
     * Product's id.
     */
    @JsonProperty("id")
    private String id;

    /**
     * Product's name;
     */
    @NotNull(message = "name_is_required")
    @NotBlank(message = "name_is_required")
    // NOSONAR: The wrapper is required. Different error messages.
    @Size(min = 4, max = 255, message = "name_invalid_length")
    private String name;

    /**
     * Product's description;
     */
    @Size(max = 100, message = "description_too_long")
    private String description;

    /**
     * Product's Price.
     */
    @NotNull(message = "price_is_required")
    @DecimalMin(value = "0.01", message = "price_value_error")
    private BigDecimal price;

    /**
     * Units available for sale. Defaults to zero when omitted.
     */
    @Min(value = 0, message = "stock_value_error")
    private Integer stock;

    /**
     * Product's categories.
     */
    private Set<Category> categories;
}
