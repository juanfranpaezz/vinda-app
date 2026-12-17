package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.mapper.SubstitutionMapper;
import com.vinda.vinda.model.dto.substitution.SubstitutionResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalSubstitution;
import com.vinda.vinda.service.ProfessionalSubstitutionService;
import com.vinda.vinda.utils.SecurityUtils;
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
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerSubstitutionController}.
 *
 * Wave B5b#2 (2026-04-25): owner substitutions for absent professionals. Tenant
 * resolution via SecurityUtils.getCurrentOwnerCompany — tested via the standard pattern.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerSubstitutionController — list + cancel")
class OwnerSubstitutionControllerTest {

    private MockMvc mockMvc;

    @Mock private ProfessionalSubstitutionService substitutionService;
    @Mock private SubstitutionMapper substitutionMapper;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerSubstitutionController controller;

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
    @DisplayName("GET / — owner lista substitutions activas → 200 + array")
    void getSubstitutions_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        ProfessionalSubstitution sub = ProfessionalSubstitution.builder().id(1L).build();
        when(substitutionService.getActiveSubstitutions(10L)).thenReturn(List.of(sub));
        when(substitutionMapper.toDTO(sub)).thenReturn(
                SubstitutionResponseDTO.builder().id(1L).build());

        mockMvc.perform(get("/api/owner/substitutions").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    @DisplayName("DELETE /{id} — owner cancela substitution → 200 + DTO")
    void cancelSubstitution_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        ProfessionalSubstitution cancelled = ProfessionalSubstitution.builder().id(42L).build();
        when(substitutionService.cancelSubstitution(42L)).thenReturn(cancelled);
        when(substitutionMapper.toDTO(cancelled)).thenReturn(
                SubstitutionResponseDTO.builder().id(42L).build());

        mockMvc.perform(delete("/api/owner/substitutions/42").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42));
    }
}
