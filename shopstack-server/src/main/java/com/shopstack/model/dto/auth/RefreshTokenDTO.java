package com.shopstack.model.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * Refresh Token DTO.
 */
@Data
public class RefreshTokenDTO {

    /**
     * Refresh token.
     */
    @NotNull(message = "refresh_token_is_required")
    @NotBlank(message = "refresh_token_is_required")
    private String refreshToken;
}
