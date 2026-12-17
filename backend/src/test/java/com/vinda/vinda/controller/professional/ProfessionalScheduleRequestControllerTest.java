package com.vinda.vinda.controller.professional;

import com.vinda.vinda.dto.ScheduleChangeRequestDTO;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.ScheduleManagementService;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link ProfessionalScheduleRequestController}.
 *
 * Wave B5b#3 (2026-04-25): critical security edge: a user can pass JWT authentication
 * but have no ProfessionalProfile — the controller catches EntityNotFoundException and
 * returns 403 explicitly. This prevents role-elevation by users who have PROFESSIONAL
 * role assignment but never completed profile creation.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProfessionalScheduleRequestController — profile guard + request workflow")
class ProfessionalScheduleRequestControllerTest {

    private MockMvc mockMvc;

    @Mock private ScheduleManagementService scheduleManagementService;
    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private ProfessionalScheduleRequestController controller;

    private UserAccount professionalUser;
    private ProfessionalProfile profile;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        professionalUser = UserAccount.builder().id(5L).email("pro@test.com").build();
        profile = ProfessionalProfile.builder().id(2L).userAccount(professionalUser).build();
    }

    private Authentication proAuth() {
        return new UsernamePasswordAuthenticationToken("pro@test.com", "n/a");
    }

    @Test
    @DisplayName("GET /pending — professional with profile gets pending requests → 200")
    void getPendingRequests_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(5L);
        when(securityUtils.getCurrentUserEmail()).thenReturn("pro@test.com");
        when(userAccountService.findById(5L)).thenReturn(professionalUser);
        when(professionalProfileService.findByUserAccount(professionalUser)).thenReturn(profile);

        ScheduleChangeRequestDTO dto = new ScheduleChangeRequestDTO();
        when(scheduleManagementService.getPendingRequests(2L)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/professional/schedule-requests/pending")
                        .principal(proAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @DisplayName("GET /pending — user passes auth but has no ProfessionalProfile → 403 (no role elevation)")
    void getPendingRequests_noProfile_returns403() throws Exception {
        // User has PROFESSIONAL role JWT but no ProfessionalProfile row — must be blocked.
        when(securityUtils.getCurrentUserId()).thenReturn(5L);
        when(securityUtils.getCurrentUserEmail()).thenReturn("pro@test.com");
        when(userAccountService.findById(5L)).thenReturn(professionalUser);
        when(professionalProfileService.findByUserAccount(professionalUser))
                .thenThrow(new EntityNotFoundException("ProfessionalProfile"));

        mockMvc.perform(get("/api/professional/schedule-requests/pending")
                        .principal(proAuth()))
                .andExpect(status().isForbidden());

        verify(scheduleManagementService, never()).getPendingRequests(anyLong());
    }

    @Test
    @DisplayName("POST /{requestId}/approve — professional approves request → 200 + success map")
    void approveRequest_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(5L);
        when(securityUtils.getCurrentUserEmail()).thenReturn("pro@test.com");
        when(userAccountService.findById(5L)).thenReturn(professionalUser);
        when(professionalProfileService.findByUserAccount(professionalUser)).thenReturn(profile);
        doNothing().when(scheduleManagementService).approveScheduleChange(eq(10L), eq(2L), any());

        mockMvc.perform(post("/api/professional/schedule-requests/10/approve")
                        .principal(proAuth())
                        .contentType("application/json")
                        .content("{\"message\":\"OK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value("true"));

        verify(scheduleManagementService, times(1)).approveScheduleChange(10L, 2L, "OK");
    }

    @Test
    @DisplayName("POST /{requestId}/reject — professional rejects request → 200 + success map")
    void rejectRequest_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(5L);
        when(securityUtils.getCurrentUserEmail()).thenReturn("pro@test.com");
        when(userAccountService.findById(5L)).thenReturn(professionalUser);
        when(professionalProfileService.findByUserAccount(professionalUser)).thenReturn(profile);
        doNothing().when(scheduleManagementService).rejectScheduleChange(anyLong(), anyLong(), any());

        mockMvc.perform(post("/api/professional/schedule-requests/10/reject")
                        .principal(proAuth())
                        .contentType("application/json")
                        .content("{\"message\":\"No disponible\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value("true"));
    }
}
