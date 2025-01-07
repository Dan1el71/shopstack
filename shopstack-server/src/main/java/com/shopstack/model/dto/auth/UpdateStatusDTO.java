package com.shopstack.model.dto.auth;

import com.shopstack.utils.UserStatus;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * Administrative account status change.
 */
@Data
public class UpdateStatusDTO {

    /**
     * New account status.
     */
    @NotNull(message = "status_is_required")
    private UserStatus status;
}
