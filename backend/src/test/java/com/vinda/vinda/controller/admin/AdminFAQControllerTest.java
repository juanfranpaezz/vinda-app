package com.vinda.vinda.controller.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.help.VindaFAQCategoryDTO;
import com.vinda.vinda.model.dto.help.VindaFAQDTO;
import com.vinda.vinda.service.VindaFAQService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link AdminFAQController}.
 *
 * Wave B5b#2 (2026-04-25): admin-only FAQ CRUD. Validation guard tested via empty body
 * (NotBlank + NotNull) — must reject 400 before reaching the service. Smoke coverage
 * for happy paths.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminFAQController — categories + FAQs CRUD")
class AdminFAQControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private VindaFAQService vindaFAQService;

    @InjectMocks private AdminFAQController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    @Test
    @DisplayName("GET /categories — admin lista categorías → 200 + array")
    void listCategories_returns200() throws Exception {
        VindaFAQCategoryDTO cat = new VindaFAQCategoryDTO(1L, "billing", "Facturación", "Billing", 1, true);
        when(vindaFAQService.getAllCategories()).thenReturn(List.of(cat));

        mockMvc.perform(get("/api/admin/faqs/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("billing"));
    }

    @Test
    @DisplayName("POST /categories — body válido → 201 + DTO")
    void createCategory_returns201() throws Exception {
        VindaFAQCategoryDTO created = new VindaFAQCategoryDTO(99L, "new", "Nueva", "New", 5, true);
        when(vindaFAQService.createCategory(any(VindaFAQCategoryDTO.class))).thenReturn(created);

        VindaFAQCategoryDTO req = new VindaFAQCategoryDTO(null, "new", "Nueva", "New", 5, true);

        mockMvc.perform(post("/api/admin/faqs/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(99));
    }

    @Test
    @DisplayName("POST / — FAQ sin question → 400 Bad Request, sin createFAQ")
    void createFaq_missingQuestion_returns400() throws Exception {
        // Validation triggers BEFORE service call — guard against partial DTOs.
        mockMvc.perform(post("/api/admin/faqs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":1,\"locale\":\"es\"}"))
                .andExpect(status().isBadRequest());

        verify(vindaFAQService, never()).createFAQ(any());
    }

    @Test
    @DisplayName("POST / — FAQ válido → 201 + DTO")
    void createFaq_returns201() throws Exception {
        VindaFAQDTO created = new VindaFAQDTO(1L, 1L, "key.faq.1", "es",
                "¿Pregunta?", "Respuesta", 1, true);
        when(vindaFAQService.createFAQ(any(VindaFAQDTO.class))).thenReturn(created);

        VindaFAQDTO req = new VindaFAQDTO(null, 1L, "key.faq.1", "es",
                "¿Pregunta?", "Respuesta", 1, true);

        mockMvc.perform(post("/api/admin/faqs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("DELETE /{id} — admin borra FAQ → 204 + service.deleteFAQ llamado")
    void deleteFaq_returns204() throws Exception {
        mockMvc.perform(delete("/api/admin/faqs/42"))
                .andExpect(status().isNoContent());

        verify(vindaFAQService, times(1)).deleteFAQ(42L);
    }
}
