package com.vinda.vinda.controller.admin;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.admin.AdminStatsDTO;
import com.vinda.vinda.service.AdminService;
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

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Unit tests for {@link AdminStatsController}.
 *
 * Wave B5b#2 (2026-04-25): admin platform stats. Smoke coverage.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminStatsController — single stats endpoint")
class AdminStatsControllerTest {

    private MockMvc mockMvc;

    @Mock private AdminService adminService;

    @InjectMocks private AdminStatsController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    @Test
    @DisplayName("GET / — admin pide stats → 200 + DTO")
    void getStats_returns200() throws Exception {
        when(adminService.getStats()).thenReturn(AdminStatsDTO.builder().build());

        mockMvc.perform(get("/api/admin/stats"))
                .andExpect(status().isOk());
    }
}
