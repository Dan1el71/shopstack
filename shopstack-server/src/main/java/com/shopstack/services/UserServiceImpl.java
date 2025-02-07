package com.shopstack.services;

import com.shopstack.exceptions.CouldntUploadPhotoException;
import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.model.User;
import com.shopstack.model.dto.auth.ChangePasswordDTO;
import com.shopstack.model.dto.auth.UserDTO;
import com.shopstack.model.dto.auth.UserInfoDTO;
import com.shopstack.repositories.RoleRepository;
import com.shopstack.repositories.UserRepository;
import com.shopstack.services.interfaces.UserService;
import com.shopstack.utils.Role;
import com.shopstack.utils.UserStatus;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

/**
 * Implementation for user service.
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    /**
     * User repository.
     */
    private final UserRepository userRepository;

    /**
     * Role repository.
     */
    private final RoleRepository roleRepository;

    /**
     * Password encoder.
     */
    private final PasswordEncoder passwordEncoder;

    /**
     * Revokes access and refresh tokens after credential or privilege changes.
     */
    private final TokenRevocationService tokenRevocationService;

    /**
     * Returns user by id.
     *
     * @param id is the user's id.
     * @return <code>Optional of User</code>.
     */
    @Override
    public User getById(Long id) {
        Optional<User> userOptional = userRepository.findById(id);

        if (userOptional.isPresent()) {
            return userOptional.get();
        } else {
            throw new EntityNotFoundException("User not found.");
        }
    }

    /**
     * Returns user by username.
     *
     * @param username is the user's username.
     * @return <code>User</code>
     */
    @Override
    @Cacheable(value = "userPhotos", key = "#username", condition = "#result != null && #result.photo != null")
    public User getByUsername(String username) {
        Optional<User> userOptional = userRepository.findByUsername(username);

        if (userOptional.isPresent()) {
            return userOptional.get();
        } else {
            throw new EntityNotFoundException("username_not_found");
        }
    }

    /**
     * Get information about a user by username.
     *
     * @param username is the user's username.
     * @return <code>UserInfoDTO</code>
     */
    @Override
    public UserInfoDTO getUserInfo(String username) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !username.equals(auth.getName())) {
            throw new AccessDeniedException("access_denied");
        }

        Optional<User> userOptional = userRepository.findByUsername(username);

        User user = userOptional.orElseThrow(() -> new EntityNotFoundException("username_not_found"));
        UserInfoDTO userInfoDTO = new UserInfoDTO();
        userInfoDTO.setRoles(user.getRoles());
        userInfoDTO.setEmail(user.getEmail());

        return userInfoDTO;
    }

    /**
     * Update photo for user.
     *
     * @param photo    is the user's photo.
     * @param username is the user's username.
     */
    @Override
    @CacheEvict(value = "userPhotos", key = "#username")
    public void updatePhoto(String username, MultipartFile photo) {
        User user = this.getByUsername(username);

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String currentUserUsername = auth.getName();

        if (!user.getUsername().equals(currentUserUsername)) {
            throw new AccessDeniedException("access_denied");
        }

        try {
            user.setPhoto(photo.getBytes());
        } catch (IOException e) {
            throw new CouldntUploadPhotoException("user_photo_not_uploaded");
        }

        userRepository.save(user);
    }

    /**
     * Updates user information.
     *
     * @param username is the user's username.
     * @param userDTO  is the user's updated information.
     */
    @Override
    public void updateUser(String username, UserDTO userDTO) {
        User user = this.getByUsername(username);

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String currentUserUsername = auth.getName();

        if (!user.getUsername().equals(currentUserUsername)) {
            throw new AccessDeniedException("access_denied");
        }

        user.setEmail(userDTO.getEmail());
        userRepository.save(user);
    }

    /**
     * Changes the authenticated user's password and ends every existing session.
     *
     * @param username is the user's username.
     * @param dto      current and new password.
     */
    @Override
    @Transactional
    public void changePassword(String username, ChangePasswordDTO dto) {
        User user = this.getByUsername(username);
        requireSelf(user);

        if (!passwordEncoder.matches(dto.getCurrentPassword(), user.getPassword())) {
            throw new InvalidInputException("current_password_invalid");
        }
        if (passwordEncoder.matches(dto.getNewPassword(), user.getPassword())) {
            throw new InvalidInputException("password_must_differ");
        }

        user.setPassword(passwordEncoder.encode(dto.getNewPassword()));
        userRepository.save(user);
        tokenRevocationService.revokeAllSessions(user);
    }

    /**
     * Changes a user's role and revokes every token issued with the old role.
     *
     * @param userId target user id.
     * @param role   new role.
     */
    @Override
    @Transactional
    public void changeRole(Long userId, Role role) {
        User user = this.getById(userId);
        com.shopstack.model.Role persistedRole = roleRepository.findByName(role.name())
                .orElseThrow(() -> new EntityNotFoundException("role_not_found"));

        user.setRoles(new HashSet<>(List.of(persistedRole)));
        userRepository.save(user);
        tokenRevocationService.revokeAllSessions(user);
    }

    /**
     * Changes a user's account status and revokes every token. Disabling an
     * account also blocks future logins through {@link com.shopstack.security.CustomUserDetailsService}.
     *
     * @param userId target user id.
     * @param status new status.
     */
    @Override
    @Transactional
    public void changeStatus(Long userId, UserStatus status) {
        User user = this.getById(userId);
        user.setStatus(status);
        userRepository.save(user);
        tokenRevocationService.revokeAllSessions(user);
    }

    /**
     * Rejects operations that target another account through a username path.
     */
    private void requireSelf(User user) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !user.getUsername().equals(auth.getName())) {
            throw new AccessDeniedException("access_denied");
        }
    }
}
