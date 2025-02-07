package com.shopstack.controllers;

import com.shopstack.model.dto.CheckoutRequestDTO;
import com.shopstack.model.dto.OrderWithPaymentDTO;
import com.shopstack.model.dto.PaginatedDTO;
import com.shopstack.model.dto.SuccessDTO;
import com.shopstack.model.dto.SuccessWithIdDTO;
import com.shopstack.services.interfaces.OrderService;
import com.shopstack.swagger.SwaggerConfig;
import com.shopstack.swagger.SwaggerHttpStatus;
import com.shopstack.swagger.SwaggerMessages;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * Order controller.
 */
@Tag(name = "6. Orders Controller", description = "These endpoints are used to perform actions on orders.")
@SecurityRequirement(name = SwaggerConfig.SECURITY_SCHEME_NAME)
@RestController
@RequestMapping("/api/order")
@Validated
@AllArgsConstructor
public class OrderController {

    /**
     * Order service.
     */
    private final OrderService orderService;

    /**
     * Places a new order.
     *
     * @param idempotencyKey  client key used to deduplicate retries.
     * @param checkoutRequest is the checkout request.
     *
     * @return SuccessDTO.
     */
    @Operation(summary = "Places a new order.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = SwaggerHttpStatus.OK, description = SwaggerMessages.PRODUCT_SUCCESSFULLY_ADDED,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.BAD_REQUEST, description = SwaggerMessages.BAD_REQUEST,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.FORBIDDEN, description = SwaggerMessages.FORBIDDEN,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.UNAUTHORIZED, description = SwaggerMessages.UNAUTHORIZED,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.INTERNAL_SERVER_ERROR, description = SwaggerMessages.INTERNAL_SERVER_ERROR,
                    content = @Content)})
    @PostMapping
    public ResponseEntity<SuccessWithIdDTO> placeOrder(
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 255) String idempotencyKey,
            @Validated @RequestBody CheckoutRequestDTO checkoutRequest) {
        Long id = this.orderService.placeOrder(checkoutRequest, idempotencyKey);

        SuccessWithIdDTO successWithIdDTO = new SuccessWithIdDTO();
        successWithIdDTO.setStatus(200);
        successWithIdDTO.setMessage("order_placed_successfully");
        successWithIdDTO.setId(id);

        return new ResponseEntity<>(successWithIdDTO, HttpStatus.OK);
    }

    /**
     * Cancels an unpaid order and releases its reserved stock.
     *
     * @param orderId is the order's ID.
     * @return SuccessDTO.
     */
    @Operation(summary = "Cancels an unpaid order and releases its stock reservation.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = SwaggerHttpStatus.OK, description = "Order cancelled.",
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.BAD_REQUEST, description = SwaggerMessages.BAD_REQUEST,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.CONFLICT, description = "Order cannot be cancelled.",
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.FORBIDDEN, description = SwaggerMessages.FORBIDDEN,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.UNAUTHORIZED, description = SwaggerMessages.UNAUTHORIZED,
                    content = @Content)})
    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<SuccessDTO> cancelOrder(@PathVariable Long orderId) {
        this.orderService.cancelOrder(orderId);

        SuccessDTO successDTO = new SuccessDTO();
        successDTO.setStatus(200);
        successDTO.setMessage("order_cancelled_successfully");

        return new ResponseEntity<>(successDTO, HttpStatus.OK);
    }

    /**
     * Gets all orders for the current user with their payment information.
     *
     * @param page page number (default 0)
     * @param size page size (default 10)
     * @return Paginated DTO of orders with payments.
     */
    @Operation(summary = "Gets all orders for the current user with their payment information.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = SwaggerHttpStatus.OK, description = SwaggerMessages.ORDERS_RETURNED,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.FORBIDDEN, description = SwaggerMessages.FORBIDDEN,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.UNAUTHORIZED, description = SwaggerMessages.UNAUTHORIZED,
                    content = @Content),
            @ApiResponse(responseCode = SwaggerHttpStatus.INTERNAL_SERVER_ERROR, description = SwaggerMessages.INTERNAL_SERVER_ERROR,
                    content = @Content)})
    @GetMapping("/my-orders")
    public ResponseEntity<PaginatedDTO<OrderWithPaymentDTO>> getUserOrders(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        PaginatedDTO<OrderWithPaymentDTO> orders = this.orderService.getUserOrders(page, size);
        return new ResponseEntity<>(orders, HttpStatus.OK);
    }

    /**
     * Gets one order and its latest payment for the current user. The storefront
     * polls this endpoint while a payment is pending confirmation.
     *
     * @param orderId order id.
     * @return order with payment information.
     */
    @Operation(summary = "Gets one order with its latest payment for the current user.")
    @GetMapping("/{orderId}")
    public ResponseEntity<OrderWithPaymentDTO> getOrder(@PathVariable Long orderId) {
        return new ResponseEntity<>(this.orderService.getOrder(orderId), HttpStatus.OK);
    }
}
