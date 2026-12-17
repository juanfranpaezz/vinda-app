package com.vinda.vinda.controller.admin;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.admin.AdminSearchResultDTO;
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

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Unit tests for {@link AdminSearchController}.
 *
 * Wave B5b#2 (2026-04-25): admin universal search endpoint. Smoke + null-query handling.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminSearchController — universal search")
class AdminSearchControllerTest {

    private MockMvc mockMvc;

    @Mock private AdminService adminService;

    @InjectMocks private AdminSearchController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    @Test
    @DisplayName("GET /?q=foo — admin busca → 200 + DTO con resultados")
    void search_withQuery_returns200() throws Exception {
        when(adminService.search("foo")).thenReturn(AdminSearchResultDTO.builder().build());

        mockMvc.perform(get("/api/admin/search").param("q", "foo"))
                .andExpect(status().isOk());

        verify(adminService, times(1)).search("foo");
    }

    @Test
    @DisplayName("GET / — sin param q (null) → 200 + service llamado con null (no NPE)")
    void search_nullQuery_returns200() throws Exception {
        // q is required=false → null is a valid input; service must handle it.
        // Without this guard, an empty admin search box would 500 instead of returning empty results.
        when(adminService.search(eq((String) null))).thenReturn(AdminSearchResultDTO.builder().build());

        mockMvc.perform(get("/api/admin/search"))
                .andExpect(status().isOk());
    }
}
