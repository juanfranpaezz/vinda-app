package com.vinda.vinda.controller;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.rating.RatingSummaryDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.RatingService;
import com.vinda.vinda.service.UserAccountService;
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
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link RatingController}.
 *
 * Wave B5b#2 (2026-04-25): public summaries (no auth) + private check/get (auth required).
 * Critical: appointment access control must reject users who are neither booker nor client
 * nor company staff — prevents reading others' ratings.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RatingController — public summary + access control")
class RatingControllerTest {

    private MockMvc mockMvc;

    @Mock private RatingService ratingService;
    @Mock private UserAccountService userAccountService;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AccessControlService accessControlService;
    @Mock private CompanyRepository companyRepository;

    @InjectMocks private RatingController controller;

    private UserAccount stranger;
    private Appointment appt;
    private Company company;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        stranger = new UserAccount();
        stranger.setId(99L);
        stranger.setEmail("stranger@test.com");

        company = Company.builder().id(10L).build();
        appt = Appointment.builder().id(100L).company(company).build();
    }

    private Authentication strangerAuth() {
        return new UsernamePasswordAuthenticationToken("stranger@test.com", "n/a");
    }

    @Test
    @DisplayName("GET /professional/{id}/summary — endpoint público (sin auth) → 200 + DTO")
    void getProfessionalSummary_returns200() throws Exception {
        RatingSummaryDTO dto = RatingSummaryDTO.builder()
                .branchAverage(4.5).totalCount(20L).hasEnoughRatings(true).build();
        when(ratingService.getProfessionalSummary(20L)).thenReturn(dto);

        mockMvc.perform(get("/api/ratings/professional/20/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchAverage").value(4.5))
                .andExpect(jsonPath("$.totalCount").value(20));
    }

    @Test
    @DisplayName("GET /branch/{id}/summary — endpoint público → 200 + DTO")
    void getBranchSummary_returns200() throws Exception {
        when(ratingService.getBranchSummary(5L)).thenReturn(
                RatingSummaryDTO.builder().branchAverage(4.0).totalCount(10L).build());

        mockMvc.perform(get("/api/ratings/branch/5/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchAverage").value(4.0));
    }

    @Test
    @DisplayName("GET /branches/summary — sin ids param → 400 (param required)")
    void getBranchesSummary_missingParam_returns400() throws Exception {
        // 'ids' is @RequestParam required by default — Spring returns 400 BAD_REQUEST.
        mockMvc.perform(get("/api/ratings/branches/summary"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /branches/summary?ids=1,2 — endpoint público → 200 + Map")
    void getBranchesSummary_returns200() throws Exception {
        when(ratingService.getBranchSummary(1L)).thenReturn(
                RatingSummaryDTO.builder().branchAverage(4.5).totalCount(10L).hasEnoughRatings(true).build());
        when(ratingService.getBranchSummary(2L)).thenReturn(
                RatingSummaryDTO.builder().branchAverage(3.5).totalCount(5L).hasEnoughRatings(false).build());

        mockMvc.perform(get("/api/ratings/branches/summary").param("ids", "1,2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.['1'].branchAverage").value(4.5))
                .andExpect(jsonPath("$.['2'].totalCount").value(5));
    }

    @Test
    @DisplayName("GET /appointment/{id}/check — usuario sin permiso (no booker, no client, no staff) → 401")
    void checkRating_unauthorizedAccess_returns401() throws Exception {
        when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appt));
        when(userAccountService.findByEmail("stranger@test.com")).thenReturn(stranger);
        // Stranger has no role in the company.
        when(accessControlService.hasAnyRoleInCompany(
                any(UserAccount.class), any(Company.class),
                eq(UserRole.OWNER), eq(UserRole.SUPERVISOR), eq(UserRole.PROFESSIONAL)))
                .thenReturn(false);

        // Controller throws UnauthorizedException → GlobalExceptionHandler maps to 401.
        // Critical: prevents random users from reading rating status of others' appointments.
        mockMvc.perform(get("/api/ratings/appointment/100/check").principal(strangerAuth()))
                .andExpect(status().isUnauthorized());

        verify(ratingService, never()).hasRating(any());
    }
}
