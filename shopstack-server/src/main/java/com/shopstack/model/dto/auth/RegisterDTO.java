package com.shopstack.model.dto.auth;

import com.shopstack.utils.Role;
import com.shopstack.validation.PasswordPolicy;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Register DTO. Role is optional and is never trusted for privileged accounts:
 * missing means USER and ADMIN is rejected.
 */
@Data
public class RegisterDTO {

    /**
     * Requested role. Only USER and SELLER are accepted.
     */
    private Role role;

    /**
     * User's email.
     */
    @Email(message = "email_is_invalid")
    @NotNull(message = "email_is_required")
    @NotBlank(message = "email_is_required")
    // NOSONAR: The wrapper is required. Different error messages.
    @Size(min = 4, max = 255, message = "email_invalid_length")
    private String email;

    /**
     * User's username.
     */
    @NotNull(message = "username_is_required")
    @NotBlank(message = "username_is_required")
    // NOSONAR: The wrapper is required. Different error messages.
    @Size(min = 4, max = 255, message = "username_invalid_length")
    private String username;

    /**
     * User's password.
     */
    @NotNull(message = "password_is_required")
    @NotBlank(message = "password_is_required")
    // NOSONAR: The wrapper is required. Different error messages.
    @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH,
            message = "password_invalid_length")
    @Pattern(regexp = PasswordPolicy.PASSWORD_REGEX, message = "password_too_weak")
    private String password;
}
