package com.vinda.vinda.controller.admin;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.admin.AdminCompanyRevenueDTO;
import com.vinda.vinda.model.dto.admin.AdminFinanceHealthDTO;
import com.vinda.vinda.model.dto.admin.AdminFinanceStatsDTO;
import com.vinda.vinda.model.enums.StatsPeriod;
import com.vinda.vinda.service.AdminFinanceService;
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
import org.springframework.data.domain.Pageable;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link AdminFinanceController}.
 *
 * Wave B5b#2 (2026-04-25): admin-only finance endpoints. No tenant filter (cross-company
 * platform view). Tests cover happy paths + that period defaults to THIS_MONTH.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminFinanceController — platform finance endpoints")
class AdminFinanceControllerTest {

    private MockMvc mockMvc;

    @Mock private AdminFinanceService adminFinanceService;

    @InjectMocks private AdminFinanceController controller;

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
    }

    @Test
    @DisplayName("GET /stats — sin period (default THIS_MONTH) → 200 + stats DTO")
    void getStats_defaultPeriod_returns200() throws Exception {
        AdminFinanceStatsDTO dto = AdminFinanceStatsDTO.builder()
                .platformGMV(BigDecimal.valueOf(150000))
                .companiesWithRevenue(12L)
                .build();
        // Default param injection: controller passes THIS_MONTH when ?period absent.
        when(adminFinanceService.getFinanceStats(StatsPeriod.THIS_MONTH)).thenReturn(dto);

        mockMvc.perform(get("/api/admin/finance/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.platformGMV").value(150000))
                .andExpect(jsonPath("$.companiesWithRevenue").value(12));

        verify(adminFinanceService, times(1)).getFinanceStats(StatsPeriod.THIS_MONTH);
    }

    @Test
    @DisplayName("GET /stats?period=TODAY → 200 + service llamado con TODAY")
    void getStats_explicitPeriod_returns200() throws Exception {
        when(adminFinanceService.getFinanceStats(StatsPeriod.TODAY))
                .thenReturn(AdminFinanceStatsDTO.builder().platformGMV(BigDecimal.ZERO).build());

        mockMvc.perform(get("/api/admin/finance/stats").param("period", "TODAY"))
                .andExpect(status().isOk());

        verify(adminFinanceService, times(1)).getFinanceStats(StatsPeriod.TODAY);
    }

    @Test
    @DisplayName("GET /companies — paginado, sort default → 200 + Page DTO")
    void getCompanyRevenues_returns200() throws Exception {
        AdminCompanyRevenueDTO item = AdminCompanyRevenueDTO.builder()
                .companyId(1L).companyName("Top").totalRevenue(BigDecimal.valueOf(50000)).build();
        Page<AdminCompanyRevenueDTO> page = new PageImpl<>(List.of(item), org.springframework.data.domain.PageRequest.of(0, 20), 1);
        when(adminFinanceService.getCompanyRevenues(eq(StatsPeriod.THIS_MONTH), any(Pageable.class)))
                .thenReturn(page);

        mockMvc.perform(get("/api/admin/finance/companies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].companyName").value("Top"))
                .andExpect(jsonPath("$.content[0].totalRevenue").value(50000));
    }

    @Test
    @DisplayName("GET /health — siempre últimos 30 días → 200 + health DTO")
    void getFinanceHealth_returns200() throws Exception {
        AdminFinanceHealthDTO dto = AdminFinanceHealthDTO.builder().build();
        when(adminFinanceService.getFinanceHealth()).thenReturn(dto);

        mockMvc.perform(get("/api/admin/finance/health"))
                .andExpect(status().isOk());
    }
}
