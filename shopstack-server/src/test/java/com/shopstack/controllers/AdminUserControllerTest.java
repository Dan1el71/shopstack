package com.shopstack.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopstack.model.dto.auth.UpdateRoleDTO;
import com.shopstack.model.dto.auth.UpdateStatusDTO;
import com.shopstack.model.User;
import com.shopstack.repositories.UserRepository;
import com.shopstack.utils.Role;
import com.shopstack.utils.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Administrative role/status changes are restricted and revoke sessions.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = AFTER_EACH_TEST_METHOD)
@ActiveProfiles("test")
class AdminUserControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Test
    @WithMockUser(username = "admin", authorities = {"ADMIN"})
    void adminCanChangeARoleAndTheTokenVersionIsBumped() throws Exception {
        User before = userRepository.findById(1L).orElseThrow();
        long versionBefore = before.getTokenVersion();

        UpdateRoleDTO dto = new UpdateRoleDTO();
        dto.setRole(Role.SELLER);

        mvc.perform(put("/api/admin/users/1/role")
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("user_role_updated_successfully"));

        User after = userRepository.findById(1L).orElseThrow();
        assertThat(after.getTokenVersion()).isGreaterThan(versionBefore);
        assertThat(after.getRoles()).extracting("name").containsExactly("SELLER");
    }

    @Test
    @WithMockUser(username = "admin", authorities = {"ADMIN"})
    void adminCanDisableAnAccount() throws Exception {
        User before = userRepository.findById(1L).orElseThrow();
        long versionBefore = before.getTokenVersion();

        UpdateStatusDTO dto = new UpdateStatusDTO();
        dto.setStatus(UserStatus.DISABLED);

        mvc.perform(put("/api/admin/users/1/status")
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("user_status_updated_successfully"));

        User after = userRepository.findById(1L).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(UserStatus.DISABLED);
        assertThat(after.getTokenVersion()).isGreaterThan(versionBefore);
    }

    @Test
    @WithMockUser(username = "user", authorities = {"USER"})
    void ordinaryUsersCannotChangeRoles() throws Exception {
        UpdateRoleDTO dto = new UpdateRoleDTO();
        dto.setRole(Role.ADMIN);

        mvc.perform(put("/api/admin/users/1/role")
                        .contentType(APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isForbidden());
    }
}
