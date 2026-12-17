package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.vinda.vinda.controller.publicapi.PublicReviewsController;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.rating.PublicReviewDTO;
import com.vinda.vinda.service.RatingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests unitarios para PublicReviewsController.
 * No requieren autenticación — endpoints públicos para landing page y CompanyPublicProfile.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PublicReviewsController")
class PublicReviewsControllerTest {

    private MockMvc mockMvc;

    @Mock private RatingService ratingService;

    @InjectMocks private PublicReviewsController controller;

    private PublicReviewDTO sampleReview;

    @BeforeEach
    void setUp() {
        ObjectMapper om = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        org.mockito.Mockito.mock(Environment.class)))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(om))
                .build();

        sampleReview = PublicReviewDTO.builder()
                .id(1L)
                .clientDisplayName("Juan P.")
                .stars(4.5)
                .reviewText("Excelente atención")
                .verified(true)
                .serviceName("Masaje relajante")
                .companyName("Test Spa")
                .createdAt(LocalDateTime.now())
                .build();
    }

    // ── GET /api/public/reviews/top ─────────────────────────────────────────

    @Nested
    @DisplayName("GET /api/public/reviews/top")
    class GetTopGlobalReviews {

        @Test
        @DisplayName("Sin parámetros → usa limit=3, retorna 200 con lista")
        void defaultLimit() throws Exception {
            when(ratingService.getTopReviewsGlobal(3)).thenReturn(List.of(sampleReview));

            mockMvc.perform(get("/api/public/reviews/top"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].id").value(1))
                    .andExpect(jsonPath("$[0].clientDisplayName").value("Juan P."))
                    .andExpect(jsonPath("$[0].reviewText").value("Excelente atención"))
                    .andExpect(jsonPath("$[0].verified").value(true));

            verify(ratingService).getTopReviewsGlobal(3);
        }

        @Test
        @DisplayName("limit=5 → pasa 5 al servicio")
        void customLimit() throws Exception {
            when(ratingService.getTopReviewsGlobal(5)).thenReturn(List.of(sampleReview));

            mockMvc.perform(get("/api/public/reviews/top").param("limit", "5"))
                    .andExpect(status().isOk());

            verify(ratingService).getTopReviewsGlobal(5);
        }

        @Test
        @DisplayName("limit=50 → se clampea a 10")
        void limitClamped() throws Exception {
            when(ratingService.getTopReviewsGlobal(10)).thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/public/reviews/top").param("limit", "50"))
                    .andExpect(status().isOk());

            verify(ratingService).getTopReviewsGlobal(10);
        }

        @Test
        @DisplayName("Lista vacía → 200 con array vacío")
        void emptyList() throws Exception {
            when(ratingService.getTopReviewsGlobal(anyInt())).thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/public/reviews/top"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$").isEmpty());
        }
    }

    // ── GET /api/public/reviews/company/{id}/top ────────────────────────────

    @Nested
    @DisplayName("GET /api/public/reviews/company/{id}/top")
    class GetTopCompanyReviews {

        @Test
        @DisplayName("companyId=1, default limit=3 → retorna 200 con lista")
        void defaultLimit() throws Exception {
            when(ratingService.getTopReviewsByCompany(1L, 3)).thenReturn(List.of(sampleReview));

            mockMvc.perform(get("/api/public/reviews/company/1/top"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].companyName").value("Test Spa"))
                    .andExpect(jsonPath("$[0].stars").value(4.5));

            verify(ratingService).getTopReviewsByCompany(1L, 3);
        }

        @Test
        @DisplayName("limit=7 → pasa 7 al servicio")
        void customLimit() throws Exception {
            when(ratingService.getTopReviewsByCompany(2L, 7)).thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/public/reviews/company/2/top").param("limit", "7"))
                    .andExpect(status().isOk());

            verify(ratingService).getTopReviewsByCompany(2L, 7);
        }

        @Test
        @DisplayName("limit=20 → se clampea a 10")
        void limitClamped() throws Exception {
            when(ratingService.getTopReviewsByCompany(1L, 10)).thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/public/reviews/company/1/top").param("limit", "20"))
                    .andExpect(status().isOk());

            verify(ratingService).getTopReviewsByCompany(1L, 10);
        }

        @Test
        @DisplayName("Empresa sin reviews → 200 con array vacío")
        void noReviews() throws Exception {
            when(ratingService.getTopReviewsByCompany(99L, 3)).thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/public/reviews/company/99/top"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isEmpty());
        }
    }
}
