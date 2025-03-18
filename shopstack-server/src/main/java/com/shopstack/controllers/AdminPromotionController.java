package com.shopstack.controllers;

import com.shopstack.model.dto.PaginatedDTO;
import com.shopstack.model.dto.PromotionDTO;
import com.shopstack.model.dto.PromotionRequestDTO;
import com.shopstack.services.interfaces.PromotionService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Administrative promotion management. The storefront quote endpoint is
 * separate and never exposes the administration surface.
 */
@Tag(name = "10. Promotions", description = "Promotion and coupon code management.")
@SecurityRequirement(name = SwaggerConfig.SECURITY_SCHEME_NAME)
@RestController
@RequestMapping("/api/admin/promotions")
@AllArgsConstructor
public class AdminPromotionController {

    private final PromotionService promotionService;

    /**
     * Creates a promotion.
     *
     * @param request promotion configuration.
     * @return the created promotion.
     */
    @Operation(summary = "Creates a promotion code (admin).")
    @PostMapping
    public ResponseEntity<PromotionDTO> create(@Valid @RequestBody PromotionRequestDTO request) {
        return new ResponseEntity<>(promotionService.create(request), HttpStatus.CREATED);
    }

    /**
     * Lists promotions.
     *
     * @param page page number.
     * @param size page size.
     * @return paginated promotions.
     */
    @Operation(summary = "Lists promotion codes (admin).")
    @GetMapping
    public ResponseEntity<PaginatedDTO<PromotionDTO>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(promotionService.list(page, size));
    }

    /**
     * Reads one promotion.
     *
     * @param promotionId promotion id.
     * @return the promotion.
     */
    @Operation(summary = "Reads one promotion code (admin).")
    @GetMapping("/{promotionId}")
    public ResponseEntity<PromotionDTO> get(@PathVariable Long promotionId) {
        return ResponseEntity.ok(promotionService.get(promotionId));
    }

    /**
     * Replaces a promotion's configuration.
     *
     * @param promotionId promotion id.
     * @param request     new configuration.
     * @return the updated promotion.
     */
    @Operation(summary = "Updates a promotion code (admin).")
    @PutMapping("/{promotionId}")
    public ResponseEntity<PromotionDTO> update(@PathVariable Long promotionId,
                                               @Valid @RequestBody PromotionRequestDTO request) {
        return ResponseEntity.ok(promotionService.update(promotionId, request));
    }
}
