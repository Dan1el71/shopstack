package com.shopstack.controllers;

import com.shopstack.model.dto.SuccessDTO;
import com.shopstack.model.dto.auth.UpdateRoleDTO;
import com.shopstack.model.dto.auth.UpdateStatusDTO;
import com.shopstack.services.interfaces.UserService;
import com.shopstack.swagger.SwaggerConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Administrative account management. Changing a role or disabling an account
 * revokes every access and refresh token that predates the change.
 */
@Tag(name = "8. Administration", description = "Administrative account operations.")
@SecurityRequirement(name = SwaggerConfig.SECURITY_SCHEME_NAME)
@RestController
@RequestMapping("/api/admin/users")
@AllArgsConstructor
public class AdminUserController {

    private final UserService userService;

    /**
     * Replaces a user's role.
     *
     * @param userId target user id.
     * @param dto    new role.
     * @return success payload.
     */
    @Operation(summary = "Changes a user's role and revokes their sessions.")
    @PutMapping("/{userId}/role")
    public ResponseEntity<SuccessDTO> changeRole(@PathVariable Long userId,
                                                 @Valid @RequestBody UpdateRoleDTO dto) {
        userService.changeRole(userId, dto.getRole());
        return ResponseEntity.ok(success("user_role_updated_successfully"));
    }

    /**
     * Enables or disables a user account.
     *
     * @param userId target user id.
     * @param dto    new status.
     * @return success payload.
     */
    @Operation(summary = "Changes a user's status and revokes their sessions.")
    @PutMapping("/{userId}/status")
    public ResponseEntity<SuccessDTO> changeStatus(@PathVariable Long userId,
                                                   @Valid @RequestBody UpdateStatusDTO dto) {
        userService.changeStatus(userId, dto.getStatus());
        return ResponseEntity.ok(success("user_status_updated_successfully"));
    }

    private SuccessDTO success(String message) {
        SuccessDTO dto = new SuccessDTO();
        dto.setStatus(HttpStatus.OK.value());
        dto.setMessage(message);
        return dto;
    }
}
