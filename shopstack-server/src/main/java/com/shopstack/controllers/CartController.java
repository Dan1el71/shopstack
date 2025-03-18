package com.shopstack.controllers;

import com.shopstack.model.dto.SuccessDTO;
import com.shopstack.services.interfaces.CartService;
import com.shopstack.swagger.SwaggerConfig;
import com.shopstack.swagger.SwaggerHttpStatus;
import com.shopstack.swagger.SwaggerMessages;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * Carts' controller.
 */
@Tag(name = "8. Cart Controller", description = "These endpoints are used to perform actions on carts.")
@SecurityRequirement(name = SwaggerConfig.SECURITY_SCHEME_NAME)
@RestController
@RequestMapping("/api/cart")
@Validated
@AllArgsConstructor
public class CartController {

    /**
     * Cart service.
     */
    private final CartService cartService;

    /**
     * Clears the cart.
     *
     * @return <code>ResponseEntity</code>
     */
    @Operation(summary = "Clears the cart.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = SwaggerHttpStatus.OK, description = SwaggerMessages.ITEM_SUCCESSFULLY_DELETED,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.BAD_REQUEST, description = SwaggerMessages.BAD_REQUEST,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.FORBIDDEN, description = SwaggerMessages.FORBIDDEN,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.UNAUTHORIZED, description = SwaggerMessages.UNAUTHORIZED,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.INTERNAL_SERVER_ERROR, description = SwaggerMessages.INTERNAL_SERVER_ERROR,
                    content = @Content)})
    @DeleteMapping("/clear")
    public ResponseEntity<SuccessDTO> clearCart() {
        cartService.clearCart();

        SuccessDTO successDTO = new SuccessDTO();
        successDTO.setStatus(200);
        successDTO.setMessage("cart_cleared_successfully");

        return new ResponseEntity<>(successDTO, HttpStatus.OK);
    }
}
