package com.vinda.vinda.controller.admin;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.admin.AdminAuditLogDTO;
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
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link AdminAuditLogController}.
 *
 * Wave B5b#2 (2026-04-25): admin audit log read. Pageable resolver wired so
 * @PageableDefault size=50 works in standalone setup.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminAuditLogController — paginated audit log")
class AdminAuditLogControllerTest {

    private MockMvc mockMvc;

    @Mock private AdminService adminService;

    @InjectMocks private AdminAuditLogController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(
                        new org.springframework.data.web.PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    @Test
    @DisplayName("GET / — admin pide audit log → 200 + Page DTO")
    void getAuditLog_returns200() throws Exception {
        AdminAuditLogDTO entry = AdminAuditLogDTO.builder().id(1L).action("LOGIN").build();
        Page<AdminAuditLogDTO> page = new PageImpl<>(List.of(entry), PageRequest.of(0, 50), 1);
        when(adminService.getAuditLog(any(Pageable.class))).thenReturn(page);

        mockMvc.perform(get("/api/admin/audit-log"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].action").value("LOGIN"));
    }
}
