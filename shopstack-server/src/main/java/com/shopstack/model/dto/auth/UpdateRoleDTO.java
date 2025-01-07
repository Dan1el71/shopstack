package com.shopstack.model.dto.auth;

import com.shopstack.utils.Role;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * Administrative role change.
 */
@Data
public class UpdateRoleDTO {

    /**
     * New role.
     */
    @NotNull(message = "role_is_required")
    private Role role;
}
