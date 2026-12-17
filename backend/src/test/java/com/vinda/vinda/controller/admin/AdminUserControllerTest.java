package com.vinda.vinda.controller.admin;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.exception.StepUpRequiredException;
import com.vinda.vinda.model.dto.admin.AdminUserDetailDTO;
import com.vinda.vinda.model.dto.admin.AdminUserListItemDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.ActionTokenService;
import com.vinda.vinda.service.AdminAuditLogService;
import com.vinda.vinda.service.AdminService;
import com.vinda.vinda.service.LoginAttemptService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link AdminUserController}.
 *
 * Wave B5b#2 (2026-04-25): admin user management. Both toggle-active AND unlock require
 * step-up tokens (R-PENTEST-03 + R-STEP-UP). Without a token, the operations must NOT
 * execute even if the JWT is valid.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminUserController — list + toggle + unlock (step-up gates)")
class AdminUserControllerTest {

    private MockMvc mockMvc;

    @Mock private AdminService adminService;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;
    @Mock private LoginAttemptService loginAttemptService;
    @Mock private AdminAuditLogService adminAuditLogService;
    @Mock private ActionTokenService actionTokenService;

    @InjectMocks private AdminUserController controller;

    private UserAccount admin;

    @BeforeEach
    void setUp() {
        // PageableHandlerMethodArgumentResolver wired so @PageableDefault works in standaloneSetup.
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(
                        new org.springframework.data.web.PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        admin = new UserAccount();
        admin.setId(1L);
        admin.setRole(com.vinda.vinda.model.enums.AccountRole.ADMIN);
    }

    @Test
    @DisplayName("GET / — admin lista usuarios paginados → 200 + Page DTO")
    void getUsers_returns200() throws Exception {
        AdminUserListItemDTO item = AdminUserListItemDTO.builder()
                .id(1L).email("test@vinda.app").fullName("Test User").build();
        Page<AdminUserListItemDTO> page = new PageImpl<>(List.of(item), org.springframework.data.domain.PageRequest.of(0, 20), 1);
        when(adminService.getUsers(any(), any(), any(), any())).thenReturn(page);

        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value("test@vinda.app"));
    }

    @Test
    @DisplayName("PUT /{id}/toggle-active — sin token step-up → 403 STEP_UP_REQUIRED")
    void toggleActive_noToken_returns403() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(admin);
        doThrow(new StepUpRequiredException("TOGGLE_USER_ACTIVE"))
                .when(actionTokenService)
                .requireValidToken(eq(admin), eq(null), eq(null), eq("TOGGLE_USER_ACTIVE"));

        mockMvc.perform(put("/api/admin/users/5/toggle-active"))
                .andExpect(status().isForbidden());

        // Without step-up, deactivation MUST NOT happen.
        verify(adminService, never()).toggleActive(any(), any(), anyString());
    }

    @Test
    @DisplayName("POST /{email}/unlock — sin token step-up → 403, sin clearFailures")
    void unlockAccount_noToken_returns403() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(admin);
        doThrow(new StepUpRequiredException("UNLOCK_ACCOUNT"))
                .when(actionTokenService)
                .requireValidToken(eq(admin), eq(null), eq(null), eq("UNLOCK_ACCOUNT"));

        mockMvc.perform(post("/api/admin/users/victim@test.com/unlock"))
                .andExpect(status().isForbidden());

        // PENTEST-03: a stolen JWT must NOT bypass brute-force protection.
        verify(loginAttemptService, never()).clearFailures(anyString());
        verify(adminAuditLogService, never()).logWithDetails(any(), anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    @DisplayName("POST /{email}/unlock — con token válido → 204 + clearFailures + audit log")
    void unlockAccount_withValidToken_returns204() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(admin);
        // valid token: no exception thrown.

        mockMvc.perform(post("/api/admin/users/victim@test.com/unlock")
                        .header("X-Action-Token-Id", "100")
                        .header("X-Action-Token", "raw"))
                .andExpect(status().isNoContent());

        verify(loginAttemptService, times(1)).clearFailures("victim@test.com");
        // Audit log MUST capture the unlock — accountability for the brute-force barrier removal.
        verify(adminAuditLogService, times(1)).logWithDetails(
                eq(admin), eq("UNLOCK_ACCOUNT"), eq("USER"), eq(null),
                eq(Map.of("unlockedEmail", "victim@test.com")), anyString());
    }

    @Test
    @DisplayName("PUT /{id}/verify-email — admin verifica email manualmente → 200 + DTO")
    void verifyEmail_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(admin);
        AdminUserDetailDTO dto = new AdminUserDetailDTO();
        dto.setId(5L);
        when(adminService.verifyEmail(eq(5L), eq(admin), anyString())).thenReturn(dto);

        mockMvc.perform(put("/api/admin/users/5/verify-email"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5));
    }
}
