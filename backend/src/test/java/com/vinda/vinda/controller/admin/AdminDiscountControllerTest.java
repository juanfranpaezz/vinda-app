package com.vinda.vinda.controller.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.exception.StepUpRequiredException;
import com.vinda.vinda.model.dto.discount.DiscountCodeCreateRequestDTO;
import com.vinda.vinda.model.dto.discount.DiscountCodeResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.DiscountType;
import com.vinda.vinda.service.ActionTokenService;
import com.vinda.vinda.service.DiscountCodeService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for AdminDiscountController.
 *
 * Verifies:
 *   1. POST /admin/discount-codes → 201 + creates code
 *   2. GET  /admin/discount-codes → 200 + paginated list
 *   3. PATCH /admin/discount-codes/{id}/toggle → 200 + toggled code
 *   4. DELETE /admin/discount-codes/{id} → 204
 *   5. Authorization: non-admin (owner) cannot access (verified at SecurityConfig level;
 *      unit tests exercise the controller directly — auth is integration-tested separately)
 */
// LENIENT: securityUtils.getCurrentUserAccount() stub in setUp() is used only by the create test;
// other tests don't call it but the stub is setUp-level for consistency across test lifecycle.
@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminDiscountController — CRUD endpoints")
class AdminDiscountControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Mock private DiscountCodeService discountCodeService;
    @Mock private SecurityUtils securityUtils;
    @Mock private ActionTokenService actionTokenService;

    @InjectMocks private AdminDiscountController controller;

    private UserAccount admin;

    @BeforeEach
    void setUp() {
        // PageableHandlerMethodArgumentResolver required: standaloneSetup does not auto-register
        // Spring Data web support, so @PageableDefault on controller methods would return 422 otherwise.
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();

        admin = new UserAccount();
        admin.setId(99L);
        admin.setEmail("admin@vinda.app");
        when(securityUtils.getCurrentUserAccount()).thenReturn(admin);
    }

    @Test
    @DisplayName("POST /admin/discount-codes — creates code and returns 201")
    void create_validRequest_returns201() throws Exception {
        DiscountCodeCreateRequestDTO req = DiscountCodeCreateRequestDTO.builder()
                .code("EARLY2026")
                .type(DiscountType.PERCENT)
                .amount(new BigDecimal("20"))
                .description("Early adopter Q2 2026")
                .build();

        DiscountCodeResponseDTO resp = DiscountCodeResponseDTO.builder()
                .id(1L)
                .code("EARLY2026")
                .type(DiscountType.PERCENT)
                .amount(new BigDecimal("20"))
                .active(true)
                .currentUses(0)
                .createdByEmail("admin@vinda.app")
                .createdAt(LocalDateTime.now())
                .build();

        when(discountCodeService.create(any(), any())).thenReturn(resp);

        mockMvc.perform(post("/api/admin/discount-codes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("EARLY2026"))
                .andExpect(jsonPath("$.type").value("PERCENT"))
                .andExpect(jsonPath("$.active").value(true));

        verify(discountCodeService).create(any(), any());
    }

    @Test
    @DisplayName("GET /admin/discount-codes — returns 200 + paginated list")
    void list_returns200() throws Exception {
        DiscountCodeResponseDTO code = DiscountCodeResponseDTO.builder()
                .id(1L).code("BETA50").type(DiscountType.FIXED)
                .amount(new BigDecimal("5000")).active(true).currentUses(2)
                .createdAt(LocalDateTime.now()).build();

        // PageImpl(list) uses Unpaged pageable whose getOffset() throws UnsupportedOperationException
        // during Jackson serialization; PageRequest must be provided explicitly.
        Page<DiscountCodeResponseDTO> page = new PageImpl<>(List.of(code), PageRequest.of(0, 20), 1);
        when(discountCodeService.listAll(any())).thenReturn(page);

        mockMvc.perform(get("/api/admin/discount-codes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].code").value("BETA50"))
                .andExpect(jsonPath("$.content[0].currentUses").value(2));
    }

    @Test
    @DisplayName("PATCH /admin/discount-codes/{id}/toggle — returns 200 + toggled code (audit log)")
    void toggle_returns200() throws Exception {
        DiscountCodeResponseDTO toggled = DiscountCodeResponseDTO.builder()
                .id(1L).code("EARLY2026").type(DiscountType.PERCENT)
                .amount(new BigDecimal("20")).active(false).currentUses(0)
                .createdAt(LocalDateTime.now()).build();

        // FIX-2: new signature takes admin + ipAddress
        when(discountCodeService.toggleActive(anyLong(), any(), anyString())).thenReturn(toggled);

        mockMvc.perform(patch("/api/admin/discount-codes/1/toggle"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        verify(discountCodeService).toggleActive(anyLong(), any(), anyString());
    }

    @Test
    @DisplayName("DELETE /admin/discount-codes/{id} with valid step-up token — returns 204")
    void delete_withValidToken_returns204() throws Exception {
        // FIX-4: step-up required. actionTokenService.requireValidToken() does nothing on success.
        doNothing().when(actionTokenService).requireValidToken(any(), any(), any(), anyString());
        // FIX-2: new signature takes admin + ipAddress
        doNothing().when(discountCodeService).delete(anyLong(), any(), anyString());

        mockMvc.perform(delete("/api/admin/discount-codes/1")
                        .header("X-Action-Token-Id", "42")
                        .header("X-Action-Token", "raw-token-value"))
                .andExpect(status().isNoContent());

        verify(discountCodeService).delete(anyLong(), any(), anyString());
    }

    @Test
    @DisplayName("DELETE /admin/discount-codes/{id} without step-up token — returns 403 STEP_UP_REQUIRED")
    void delete_withoutStepUpToken_returns403() throws Exception {
        // FIX-4: missing token → requireValidToken throws StepUpRequiredException → 403.
        // Null tokenId (header absent) + null rawToken triggers STEP_UP_REQUIRED immediately.
        doThrow(new StepUpRequiredException("DELETE_DISCOUNT_CODE"))
                .when(actionTokenService).requireValidToken(any(), isNull(), isNull(), anyString());

        mockMvc.perform(delete("/api/admin/discount-codes/1"))
                .andExpect(status().isForbidden());

        // Service should NOT be called when step-up fails
        verify(discountCodeService, never()).delete(anyLong(), any(), anyString());
    }

    @Test
    @DisplayName("POST with invalid code (too short) → 400")
    void create_invalidCode_returns400() throws Exception {
        DiscountCodeCreateRequestDTO req = DiscountCodeCreateRequestDTO.builder()
                .code("AB") // too short: min 3
                .type(DiscountType.PERCENT)
                .amount(new BigDecimal("10"))
                .build();

        mockMvc.perform(post("/api/admin/discount-codes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }
}
