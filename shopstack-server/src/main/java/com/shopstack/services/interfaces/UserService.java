package com.shopstack.services.interfaces;

import com.shopstack.model.User;
import com.shopstack.model.dto.auth.ChangePasswordDTO;
import com.shopstack.model.dto.auth.UserDTO;
import com.shopstack.model.dto.auth.UserInfoDTO;
import com.shopstack.utils.Role;
import com.shopstack.utils.UserStatus;
import org.springframework.web.multipart.MultipartFile;

/**
 * Interface for user service.
 */
public interface UserService {

    /**
     * Returns user by id.
     *
     * @param id is the user's id.
     * @return <code>User</code>
     */
    User getById(final Long id);

    /**
     * Returns user by username.
     *
     * @param username is the user's username.
     * @return <code>User</code>
     */
    User getByUsername(final String username);

    /**
     * Get information about a user by username.
     *
     * @param username is the user's username.
     * @return <code>UserInfoDTO</code>
     */
    UserInfoDTO getUserInfo(String username);

    /**
     * Update photo for user.
     *
     * @param photo    is the user's photo.
     * @param username is the user's username.
     */
    void updatePhoto(String username, MultipartFile photo);

    /**
     * Updates user information.
     *
     * @param username is the user's username.
     * @param userDTO  is the user's updated information.
     */
    void updateUser(String username, UserDTO userDTO);

    /**
     * Changes the authenticated user's password and revokes every session.
     *
     * @param username is the user's username.
     * @param dto      current and new password.
     */
    void changePassword(String username, ChangePasswordDTO dto);

    /**
     * Changes a user's role and revokes every token issued with the old role.
     *
     * @param userId target user id.
     * @param role   new role.
     */
    void changeRole(Long userId, Role role);

    /**
     * Changes a user's account status and revokes every token.
     *
     * @param userId target user id.
     * @param status new status.
     */
    void changeStatus(Long userId, UserStatus status);
}
