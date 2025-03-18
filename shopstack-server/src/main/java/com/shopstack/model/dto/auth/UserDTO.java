package com.shopstack.model.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * User DTO.
 */
@Data
public class UserDTO {

    /**
     * User's email.
     */
    @Email(message = "email_is_invalid")
    @NotNull(message = "email_is_required")
    @NotBlank(message = "email_is_required")
    // NOSONAR: The wrapper is required. Different error messages.
    @Size(min = 4, max = 255, message = "email_invalid_length")
    private String email;
}
