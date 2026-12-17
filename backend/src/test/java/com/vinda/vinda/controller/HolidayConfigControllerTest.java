package com.vinda.vinda.controller;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.holiday.HolidayDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.CompanyCustomBlockedDateRepository;
import com.vinda.vinda.repository.CompanyExcludedHolidayRepository;
import com.vinda.vinda.repository.CompanyHolidayConfigRepository;
import com.vinda.vinda.service.HolidayService;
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

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link HolidayConfigController}.
 *
 * Wave B5b#2 (2026-04-25): holiday config CRUD per company. Focus: cross-tenant guard
 * (resolveAndValidate must throw when companyId mismatches the owner's company).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("HolidayConfigController — public holidays + tenant guard")
class HolidayConfigControllerTest {

    private MockMvc mockMvc;

    @Mock private CompanyHolidayConfigRepository holidayConfigRepository;
    @Mock private CompanyExcludedHolidayRepository excludedHolidayRepository;
    @Mock private CompanyCustomBlockedDateRepository customBlockedDateRepository;
    @Mock private HolidayService holidayService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private HolidayConfigController controller;

    private UserAccount ownerA;
    private Company companyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownerA = new UserAccount();
        ownerA.setId(1L);

        companyA = Company.builder().id(10L).owner(ownerA).build();
    }

    @Test
    @DisplayName("GET /api/holidays — endpoint público (sin auth) → 200 + array de feriados")
    void getHolidays_public_returns200() throws Exception {
        // HolidayDTO is a record — use canonical constructor.
        HolidayDTO h = new HolidayDTO(java.time.LocalDate.of(2026, 1, 1), "Año Nuevo");
        when(holidayService.getHolidaysWithNamesForYear(anyString(), anyInt()))
                .thenReturn(List.of(h));

        mockMvc.perform(get("/api/holidays").param("country", "AR").param("year", "2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Año Nuevo"));
    }

    @Test
    @DisplayName("GET /api/holidays — service lanza excepción → 200 + array vacío (degraded gracefully)")
    void getHolidays_serviceFails_returnsEmptyList() throws Exception {
        // Critical: holiday data outage MUST NOT take down the booking widget — fallback to empty.
        when(holidayService.getHolidaysWithNamesForYear(anyString(), anyInt()))
                .thenThrow(new RuntimeException("API down"));

        mockMvc.perform(get("/api/holidays").param("country", "AR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("GET /holiday-config — owner pide config de OTRA empresa → 422 (tenant guard)")
    void getConfig_crossTenant_returns422() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        // Owner is owner of companyA (id=10) only — asking for id=99 throws IllegalState → 422.
        when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));

        mockMvc.perform(get("/api/owner/companies/99/holiday-config"))
                .andExpect(status().isUnprocessableEntity());

        // Critical: NO holiday config query for foreign company.
        verify(holidayConfigRepository, never()).findByCompanyId(any());
    }
}
