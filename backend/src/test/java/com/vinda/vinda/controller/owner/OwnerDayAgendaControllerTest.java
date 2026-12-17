package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.owner.OwnerDayAgendaDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.OwnerDayAgendaService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerDayAgendaController}.
 *
 * Wave B5b#2 (2026-04-25): owner day agenda. R-04 cross-tenant guard tested here:
 * an owner of company A asking for company B's agenda must be 403 — agenda exposes
 * sensitive client/service data.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerDayAgendaController — agenda + tenant guard")
class OwnerDayAgendaControllerTest {

    private MockMvc mockMvc;

    @Mock private OwnerDayAgendaService ownerDayAgendaService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerDayAgendaController controller;

    private UserAccount ownerA;
    private Company companyA;

    @BeforeEach
    void setUp() {
        // Register a Jackson MappingJackson2HttpMessageConverter with JavaTimeModule so LocalDate
        // serializes as ISO string ("2026-05-01"), not as a 3-element array [2026,5,1].
        // standaloneSetup uses a barebones converter that does NOT auto-register modules.
        com.fasterxml.jackson.databind.ObjectMapper jacksonMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        org.springframework.http.converter.json.MappingJackson2HttpMessageConverter converter =
                new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(jacksonMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setMessageConverters(converter)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownerA = UserAccount.builder().id(1L).build();
        companyA = Company.builder().id(10L).owner(ownerA).build();
    }

    @Test
    @DisplayName("GET / — owner pide agenda de su empresa con date válido → 200 + DTO")
    void getDayAgenda_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.OWNER))
                .thenReturn(List.of(companyA));
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.SUPERVISOR))
                .thenReturn(Collections.emptyList());
        when(ownerDayAgendaService.getAgenda(eq(10L), any(LocalDate.class)))
                .thenReturn(OwnerDayAgendaDTO.builder().date(LocalDate.of(2026, 5, 1)).build());

        mockMvc.perform(get("/api/owner/companies/10/agenda").param("date", "2026-05-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-05-01"));
    }

    @Test
    @DisplayName("GET / — companyId AJENO → 403 AccessDenied, sin getAgenda")
    void getDayAgenda_crossTenant_returns403() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.OWNER))
                .thenReturn(List.of(companyA));
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.SUPERVISOR))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/owner/companies/99/agenda").param("date", "2026-05-01"))
                .andExpect(status().isForbidden());

        // R-04: agenda data must NOT be queried for foreign companies.
        verify(ownerDayAgendaService, never()).getAgenda(any(), any());
    }

    @Test
    @DisplayName("GET / — sin param date → 400 Bad Request")
    void getDayAgenda_missingDate_returns400() throws Exception {
        // @RequestParam without required=false → 400 if missing.
        mockMvc.perform(get("/api/owner/companies/10/agenda"))
                .andExpect(status().isBadRequest());
    }
}
