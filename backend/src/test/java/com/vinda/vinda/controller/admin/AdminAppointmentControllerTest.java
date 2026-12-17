package com.vinda.vinda.controller.admin;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.admin.AdminAppointmentListItemDTO;
import com.vinda.vinda.service.AdminService;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link AdminAppointmentController}.
 *
 * Wave B5b#2 (2026-04-25): admin paginated appointment listing across all tenants.
 * Filter params (companyId, status, dateFrom/To) are pass-through to the service —
 * these tests verify the wiring + that includeSoftDeleted defaults to false (data privacy).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminAppointmentController — cross-tenant paginated list")
class AdminAppointmentControllerTest {

    private MockMvc mockMvc;

    @Mock private AdminService adminService;

    @InjectMocks private AdminAppointmentController controller;

    @BeforeEach
    void setUp() {
        // Pageable resolver mandatory in standaloneSetup for @PageableDefault to work.
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(
                        new org.springframework.data.web.PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    @Test
    @DisplayName("GET / — sin filtros → 200 + Page DTO (default size=20, includeSoftDeleted=false)")
    void getAppointments_returns200() throws Exception {
        AdminAppointmentListItemDTO item = AdminAppointmentListItemDTO.builder()
                .id(1L).clientName("Test Client").build();
        Page<AdminAppointmentListItemDTO> page = new PageImpl<>(List.of(item), PageRequest.of(0, 20), 1);
        when(adminService.getAppointments(
                any(), any(), any(), any(), any(),
                anyBoolean(), any(Pageable.class)))
                .thenReturn(page);

        mockMvc.perform(get("/api/admin/appointments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1));

        // Default includeSoftDeleted MUST be false — admins should not auto-see soft-deleted records.
        verify(adminService, times(1)).getAppointments(
                any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.eq(false), any(Pageable.class));
    }

    @Test
    @DisplayName("GET /?includeSoftDeleted=true — admin pide soft-deleted explícitamente → 200 + flag pasado")
    void getAppointments_includeSoftDeleted_passed() throws Exception {
        when(adminService.getAppointments(
                any(), any(), any(), any(), any(), anyBoolean(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(java.util.List.of(), PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/api/admin/appointments").param("includeSoftDeleted", "true"))
                .andExpect(status().isOk());

        verify(adminService, times(1)).getAppointments(
                any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.eq(true), any(Pageable.class));
    }
}
