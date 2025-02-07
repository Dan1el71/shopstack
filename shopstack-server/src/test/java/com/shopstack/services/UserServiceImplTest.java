package com.shopstack.services;

import com.shopstack.exceptions.CouldntUploadPhotoException;
import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.model.Role;
import com.shopstack.model.User;
import com.shopstack.model.dto.auth.ChangePasswordDTO;
import com.shopstack.model.dto.auth.UserDTO;
import com.shopstack.model.dto.auth.UserInfoDTO;
import com.shopstack.repositories.RoleRepository;
import com.shopstack.repositories.UserRepository;
import com.shopstack.utils.UserStatus;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private TokenRevocationService tokenRevocationService;

    @InjectMocks
    private UserServiceImpl userService;

    @Mock
    private SecurityContext securityContext;

    @Mock
    private Authentication authentication;

    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = new User();
        testUser.setId(1L);
        testUser.setUsername("testuser");
        testUser.setEmail("test@example.com");
        testUser.setPassword("password123");
        
        Role role = new Role();
        role.setId(1L);
        role.setName("USER");
        Set<Role> roles = new HashSet<>();
        roles.add(role);
        testUser.setRoles(roles);
    }

    @Test
    void userEntitiesAreNotCachedBecauseTheyContainCredentialState() throws NoSuchMethodException {
        assertFalse(UserServiceImpl.class.getMethod("getByUsername", String.class)
                        .isAnnotationPresent(org.springframework.cache.annotation.Cacheable.class),
                "getByUsername must read from the database: a cached User would expose the hash and bypass revocation");
    }

    @Test
    void testGetByIdUserExistsReturnsUser() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(testUser));

        User result = userService.getById(1L);
        assertNotNull(result);
        assertEquals("testuser", result.getUsername());
        assertEquals("test@example.com", result.getEmail());
        verify(userRepository, times(1)).findById(1L);
    }

    @Test
    void testGetByIdUserDoesNotExistThrowsException() {
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> userService.getById(999L));
        verify(userRepository, times(1)).findById(999L);
    }

    @Test
    void testGetByUsernameUserExistsReturnsUser() {
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));

        User result = userService.getByUsername("testuser");
        assertNotNull(result);
        assertEquals("testuser", result.getUsername());
        assertEquals("test@example.com", result.getEmail());
        verify(userRepository, times(1)).findByUsername("testuser");
    }

    @Test
    void testGetByUsernameUserDoesNotExistThrowsException() {
        when(userRepository.findByUsername("nonexistent")).thenReturn(Optional.empty());

        EntityNotFoundException exception = assertThrows(EntityNotFoundException.class, 
            () -> userService.getByUsername("nonexistent"));
        assertEquals("username_not_found", exception.getMessage());
        verify(userRepository, times(1)).findByUsername("nonexistent");
    }

    @Test
    void testGetUserInfoUserExistsReturnsUserInfoDTO() {
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));
        when(authentication.getName()).thenReturn("testuser");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);

        UserInfoDTO result = userService.getUserInfo("testuser");
        assertNotNull(result);
        assertEquals("test@example.com", result.getEmail());
        assertEquals(1, result.getRoles().size());
        assertTrue(result.getRoles().stream().anyMatch(r -> "USER".equals(r.getName())));
        verify(userRepository, times(1)).findByUsername("testuser");
    }

    @Test
    void testGetUserInfoUserDoesNotExistThrowsException() {
        when(userRepository.findByUsername("nonexistent")).thenReturn(Optional.empty());
        when(authentication.getName()).thenReturn("nonexistent");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);

        EntityNotFoundException exception = assertThrows(EntityNotFoundException.class, 
            () -> userService.getUserInfo("nonexistent"));
        assertEquals("username_not_found", exception.getMessage());
    }

    @Test
    void testGetUserInfoOfAnotherUserIsForbidden() {
        when(authentication.getName()).thenReturn("intruder");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);

        AccessDeniedException exception = assertThrows(AccessDeniedException.class,
            () -> userService.getUserInfo("testuser"));

        assertEquals("access_denied", exception.getMessage());
        verify(userRepository, never()).findByUsername(any());
    }

    @Test
    void testUpdatePhotoValidUserSuccess() throws IOException {
        byte[] photoBytes = "test photo".getBytes();
        MultipartFile photo = mock(MultipartFile.class);
        when(photo.getBytes()).thenReturn(photoBytes);
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));
        when(authentication.getName()).thenReturn("testuser");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);

        userService.updatePhoto("testuser", photo);

        assertArrayEquals(photoBytes, testUser.getPhoto());
        verify(userRepository, times(1)).save(testUser);
    }

    @Test
    void testUpdatePhotoUnauthorizedUserThrowsAccessDeniedException() throws IOException {
        MultipartFile photo = mock(MultipartFile.class);
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));
        when(authentication.getName()).thenReturn("differentuser");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);

        assertThrows(AccessDeniedException.class, () -> userService.updatePhoto("testuser", photo));
        verify(userRepository, never()).save(any());
    }

    @Test
    void testUpdatePhotoIOExceptionThrownThrowsCouldntUploadPhotoException() throws IOException {
        MultipartFile photo = mock(MultipartFile.class);
        when(photo.getBytes()).thenThrow(new IOException("File error"));
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));
        when(authentication.getName()).thenReturn("testuser");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);

        CouldntUploadPhotoException exception = assertThrows(CouldntUploadPhotoException.class, 
            () -> userService.updatePhoto("testuser", photo));
        assertEquals("user_photo_not_uploaded", exception.getMessage());
        verify(userRepository, never()).save(any());
    }

    @Test
    void testUpdateUserValidUserSuccess() {
        UserDTO userDTO = new UserDTO();
        userDTO.setEmail("newemail@example.com");
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));
        when(authentication.getName()).thenReturn("testuser");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);

        userService.updateUser("testuser", userDTO);

        assertEquals("newemail@example.com", testUser.getEmail());
        verify(userRepository, times(1)).save(testUser);
    }

    @Test
    void testUpdateUserUnauthorizedUserThrowsAccessDeniedException() {
        UserDTO userDTO = new UserDTO();
        userDTO.setEmail("newemail@example.com");
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));
        when(authentication.getName()).thenReturn("differentuser");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);

        assertThrows(AccessDeniedException.class, () -> userService.updateUser("testuser", userDTO));
        verify(userRepository, never()).save(any());
    }

    @Test
    void testUpdateUserUserNotFoundThrowsEntityNotFoundException() {
        UserDTO userDTO = new UserDTO();
        userDTO.setEmail("newemail@example.com");
        when(userRepository.findByUsername("nonexistent")).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> userService.updateUser("nonexistent", userDTO));
        verify(userRepository, never()).save(any());
    }

    @Test
    void changingThePasswordVerifiesTheCurrentOneAndRevokesSessions() {
        ChangePasswordDTO dto = new ChangePasswordDTO();
        dto.setCurrentPassword("Old!Passw0rd");
        dto.setNewPassword("New!Passw0rd2026");
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));
        when(authentication.getName()).thenReturn("testuser");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);
        when(passwordEncoder.matches("Old!Passw0rd", "password123")).thenReturn(true);
        when(passwordEncoder.matches("New!Passw0rd2026", "password123")).thenReturn(false);
        when(passwordEncoder.encode("New!Passw0rd2026")).thenReturn("encoded-new");

        userService.changePassword("testuser", dto);

        assertEquals("encoded-new", testUser.getPassword());
        verify(tokenRevocationService).revokeAllSessions(testUser);
    }

    @Test
    void changingThePasswordWithAWrongCurrentPasswordIsRejected() {
        ChangePasswordDTO dto = new ChangePasswordDTO();
        dto.setCurrentPassword("Wrong!Passw0rd");
        dto.setNewPassword("New!Passw0rd2026");
        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(testUser));
        when(authentication.getName()).thenReturn("testuser");
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);
        when(passwordEncoder.matches("Wrong!Passw0rd", "password123")).thenReturn(false);

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> userService.changePassword("testuser", dto));

        assertEquals("current_password_invalid", exception.getMessage());
        verify(tokenRevocationService, never()).revokeAllSessions(any(User.class));
        verify(userRepository, never()).save(any());
    }

    @Test
    void changingARoleRevokesSessions() {
        Role storedRole = new Role();
        storedRole.setId(3L);
        storedRole.setName("SELLER");
        when(userRepository.findById(1L)).thenReturn(Optional.of(testUser));
        when(roleRepository.findByName("SELLER")).thenReturn(Optional.of(storedRole));

        userService.changeRole(1L, com.shopstack.utils.Role.SELLER);

        assertTrue(testUser.getRoles().stream().anyMatch(role -> "SELLER".equals(role.getName())));
        verify(tokenRevocationService).revokeAllSessions(testUser);
    }

    @Test
    void disablingAnAccountRevokesSessions() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(testUser));

        userService.changeStatus(1L, UserStatus.DISABLED);

        assertEquals(UserStatus.DISABLED, testUser.getStatus());
        verify(tokenRevocationService).revokeAllSessions(testUser);
    }
}
