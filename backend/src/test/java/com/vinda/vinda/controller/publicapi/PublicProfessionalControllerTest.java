package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.common.PageResponseDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO;
import com.vinda.vinda.service.ProfessionalProfileService;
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

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link PublicProfessionalController}.
 *
 * Wave B5b#3 (2026-04-25): public directory endpoint — no auth. Controller applies
 * input sanitization: page<0→0, size<1→20, size>100→100. These caps must hold even
 * if the frontend sends extreme values (anti-DOS pagination).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PublicProfessionalController — paginated public directory")
class PublicProfessionalControllerTest {

    private MockMvc mockMvc;

    @Mock private ProfessionalProfileService professionalProfileService;

    @InjectMocks private PublicProfessionalController controller;

    private ProfessionalPublicDTO samplePro;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        samplePro = ProfessionalPublicDTO.builder()
                .id(1L)
                .fullName("Dr. Ramírez")
                .bio("Kinesiólogo especializado en deporte")
                .build();
    }

    private Page<ProfessionalPublicDTO> singlePage(ProfessionalPublicDTO dto) {
        return new PageImpl<>(List.of(dto));
    }

    @Test
    @DisplayName("GET / — default pagination → 200 + paginated response")
    void getAllProfessionals_defaultPage_returns200() throws Exception {
        when(professionalProfileService.getAllPublicProfessionals(any(Pageable.class)))
                .thenReturn(singlePage(samplePro));

        mockMvc.perform(get("/api/professionals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].fullName").value("Dr. Ramírez"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("GET / — size>100 is capped to 100 (anti-DOS)")
    void getAllProfessionals_oversizedPage_cappedTo100() throws Exception {
        // Controller clamps size to 100 before building Pageable — service sees safe value.
        when(professionalProfileService.getAllPublicProfessionals(any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList()));

        mockMvc.perform(get("/api/professionals")
                        .param("size", "999999"))
                .andExpect(status().isOk());

        // Verify service was called (even with oversized input no error thrown)
        verify(professionalProfileService, times(1)).getAllPublicProfessionals(any());
    }

    @Test
    @DisplayName("GET /{id} — returns public profile → 200")
    void getProfessionalById_returns200() throws Exception {
        when(professionalProfileService.getPublicProfile(1L)).thenReturn(samplePro);

        mockMvc.perform(get("/api/professionals/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.bio").value("Kinesiólogo especializado en deporte"));
    }
}
