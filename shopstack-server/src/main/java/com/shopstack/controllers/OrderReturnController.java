package com.shopstack.controllers;

import com.shopstack.model.dto.CreateReturnRequestDTO;
import com.shopstack.model.dto.OrderReturnDTO;
import com.shopstack.model.dto.PaginatedDTO;
import com.shopstack.services.interfaces.OrderReturnService;
import com.shopstack.swagger.SwaggerConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Return requests. Customers open and read their own requests; sellers and
 * admins decide them. Ownership and role checks live in the service.
 */
@Tag(name = "9. Returns", description = "Customer returns, approvals and refunds.")
@SecurityRequirement(name = SwaggerConfig.SECURITY_SCHEME_NAME)
@RestController
@RequestMapping("/api/returns")
@AllArgsConstructor
public class OrderReturnController {

    private final OrderReturnService orderReturnService;

    /**
     * Opens a return request for a paid order.
     *
     * @param request requested lines and reason.
     * @return the created request.
     */
    @Operation(summary = "Opens a return request for a paid order.")
    @PostMapping
    public ResponseEntity<OrderReturnDTO> create(@Valid @RequestBody CreateReturnRequestDTO request) {
        return new ResponseEntity<>(orderReturnService.createReturn(request), HttpStatus.CREATED);
    }

    /**
     * Returns the current customer's requests.
     *
     * @param page page number.
     * @param size page size.
     * @return paginated returns.
     */
    @Operation(summary = "Lists the current customer's return requests.")
    @GetMapping("/my")
    public ResponseEntity<PaginatedDTO<OrderReturnDTO>> myReturns(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(orderReturnService.getMyReturns(page, size));
    }

    /**
     * Returns requests whose every product belongs to the seller. Mixed returns
     * are visible to their owner and to admins only.
     *
     * @param page page number.
     * @param size page size.
     * @return paginated returns.
     */
    @Operation(summary = "Lists return requests whose products all belong to the seller.")
    @GetMapping("/seller")
    public ResponseEntity<PaginatedDTO<OrderReturnDTO>> sellerReturns(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(orderReturnService.getSellerReturns(page, size));
    }

    /**
     * Returns every request. Administrator only.
     *
     * @param page page number.
     * @param size page size.
     * @return paginated returns.
     */
    @Operation(summary = "Lists every return request (admin).")
    @GetMapping("/admin")
    public ResponseEntity<PaginatedDTO<OrderReturnDTO>> adminReturns(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(orderReturnService.getAllReturns(page, size));
    }

    /**
     * Returns one request if the caller may see it.
     *
     * @param returnId return id.
     * @return return details.
     */
    @Operation(summary = "Returns one return request.")
    @GetMapping("/{returnId}")
    public ResponseEntity<OrderReturnDTO> get(@PathVariable Long returnId) {
        return ResponseEntity.ok(orderReturnService.getReturn(returnId));
    }

    /**
     * Approves a request, restores stock and requests the refund.
     *
     * @param returnId return id.
     * @return updated request.
     */
    @Operation(summary = "Approves a return, restores stock and requests the refund.")
    @PostMapping("/{returnId}/approve")
    public ResponseEntity<OrderReturnDTO> approve(@PathVariable Long returnId) {
        return ResponseEntity.ok(orderReturnService.approve(returnId));
    }

    /**
     * Rejects a pending return.
     *
     * @param returnId return id.
     * @return updated request.
     */
    @Operation(summary = "Rejects a pending return.")
    @PostMapping("/{returnId}/reject")
    public ResponseEntity<OrderReturnDTO> reject(@PathVariable Long returnId) {
        return ResponseEntity.ok(orderReturnService.reject(returnId));
    }
}
