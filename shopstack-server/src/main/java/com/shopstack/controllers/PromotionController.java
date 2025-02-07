package com.shopstack.controllers;

import com.shopstack.model.dto.PromotionQuoteDTO;
import com.shopstack.model.dto.PromotionQuoteRequestDTO;
import com.shopstack.services.interfaces.OrderService;
import com.shopstack.swagger.SwaggerConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Buyer-facing coupon quote. The code is validated against the persisted cart;
 * checkout still recalculates everything inside its own transaction.
 */
@Tag(name = "5. Promotions", description = "Coupon validation for the storefront.")
@SecurityRequirement(name = SwaggerConfig.SECURITY_SCHEME_NAME)
@RestController
@RequestMapping("/api/promotions")
@AllArgsConstructor
public class PromotionController {

    private final OrderService orderService;

    /**
     * Quotes a coupon against the authenticated user's cart.
     *
     * @param request coupon code.
     * @return discount and payable total.
     */
    @Operation(summary = "Validates a coupon against the current cart.")
    @PostMapping("/quote")
    public ResponseEntity<PromotionQuoteDTO> quote(
            @Valid @RequestBody PromotionQuoteRequestDTO request) {
        return ResponseEntity.ok(orderService.quotePromotion(request.getCode()));
    }
}
