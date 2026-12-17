package com.vinda.vinda.controller.owner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.membership.MembershipPlanRequestDTO;
import com.vinda.vinda.model.dto.membership.MembershipPlanResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.MembershipService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerMembershipController}.
 *
 * Wave B5b#2 (2026-04-25): membership plans + activations are owner-controlled CRUD.
 * Tenant boundary delegated to SecurityUtils.getCurrentOwnerCompany. Plan create/delete
 * MUST always pass the resolved companyId to the service (not user-supplied) — verified
 * via interaction.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerMembershipController — plans + memberships CRUD")
class OwnerMembershipControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private MembershipService membershipService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerMembershipController controller;

    private Company companyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        companyA = Company.builder().id(10L).name("Test Co").build();
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner@test.com", "n/a");
    }

    @Test
    @DisplayName("GET /plans — owner lista planes de membresía → 200 + array")
    void getPlans_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        MembershipPlanResponseDTO plan = MembershipPlanResponseDTO.builder()
                .id(1L).companyId(10L).name("Mensual").durationDays(30)
                .price(BigDecimal.valueOf(15000)).build();
        when(membershipService.getPlansByCompany(10L)).thenReturn(List.of(plan));

        mockMvc.perform(get("/api/owner/memberships/plans").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Mensual"))
                .andExpect(jsonPath("$[0].companyId").value(10));
    }

    @Test
    @DisplayName("POST /plans — owner crea plan válido → 201 Created + DTO")
    void createPlan_returns201() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        MembershipPlanResponseDTO created = MembershipPlanResponseDTO.builder()
                .id(99L).companyId(10L).name("Trimestral").durationDays(90).build();
        when(membershipService.createPlan(eq(companyA), any(MembershipPlanRequestDTO.class)))
                .thenReturn(created);

        MembershipPlanRequestDTO req = MembershipPlanRequestDTO.builder()
                .name("Trimestral").durationDays(90).price(BigDecimal.valueOf(40000)).build();

        mockMvc.perform(post("/api/owner/memberships/plans")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(99));

        // Tenant guard: createPlan MUST be called with the resolved companyA (not a user-supplied id).
        verify(membershipService, times(1))
                .createPlan(eq(companyA), any(MembershipPlanRequestDTO.class));
    }

    @Test
    @DisplayName("POST /plans — body sin name (validación) → 400 Bad Request")
    void createPlan_missingName_returns400() throws Exception {
        // Validation kicks in BEFORE controller logic — securityUtils not even called.
        mockMvc.perform(post("/api/owner/memberships/plans")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationDays\":30}"))
                .andExpect(status().isBadRequest());

        verify(membershipService, never()).createPlan(any(), any());
    }

    @Test
    @DisplayName("DELETE /plans/{id} — owner elimina plan → 204 + service.delete con companyId resolved")
    void deletePlan_returns204() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);

        mockMvc.perform(delete("/api/owner/memberships/plans/5").principal(ownerAuth()))
                .andExpect(status().isNoContent());

        // Critical: deletePlan must receive the resolved companyId — not a path param the user can change.
        verify(membershipService, times(1)).deletePlan(5L, 10L);
    }
}
