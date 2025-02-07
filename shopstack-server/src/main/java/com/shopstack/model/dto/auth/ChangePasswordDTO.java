package com.shopstack.model.dto.auth;

import com.shopstack.validation.PasswordPolicy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Authenticated password change. The current password is required even though
 * the caller already holds an access token, so a stolen token alone cannot
 * lock the legitimate owner out of the account.
 */
@Data
public class ChangePasswordDTO {

    /**
     * Current password.
     */
    @NotNull(message = "current_password_is_required")
    @NotBlank(message = "current_password_is_required")
    private String currentPassword;

    /**
     * New password. The same policy as registration applies.
     */
    @NotNull(message = "password_is_required")
    @NotBlank(message = "password_is_required")
    @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH,
            message = "password_invalid_length")
    @Pattern(regexp = PasswordPolicy.PASSWORD_REGEX, message = "password_too_weak")
    private String newPassword;
}
