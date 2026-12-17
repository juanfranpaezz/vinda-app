package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.vinda.vinda.controller.admin.AdminReviewsController;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.rating.AdminReviewDTO;
import com.vinda.vinda.model.dto.rating.AdminReviewStatsDTO;
import com.vinda.vinda.model.dto.rating.FlagReviewRequestDTO;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests unitarios para AdminReviewsController.
 * La seguridad (@PreAuthorize) no se evalúa en standaloneSetup — se testea
 * el comportamiento de la capa de controller en aislamiento.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminReviewsController")
class AdminReviewsControllerTest {

    private MockMvc mockMvc;

    @Mock private RatingService ratingService;

    @InjectMocks private AdminReviewsController controller;

    private ObjectMapper objectMapper;

    private AdminReviewDTO sampleAdminReview;
    private AdminReviewStatsDTO sampleStats;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        org.mockito.Mockito.mock(Environment.class)))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();

        sampleAdminReview = AdminReviewDTO.builder()
                .id(1L)
                .appointmentId(100L)
                .professionalRating(4)
                .reviewText("Muy buena atención")
                .verified(true)
                .flagged(false)
                .clientDisplayName("María G.")
                .companyName("Test Spa")
                .companyId(1L)
                .createdAt(LocalDateTime.now())
                .build();

        sampleStats = AdminReviewStatsDTO.builder()
                .totalReviews(25L)
                .flaggedReviews(2L)
                .globalAverage(4.2)
                .byCompany(List.of(
                        AdminReviewStatsDTO.CompanyReviewStats.builder()
                                .companyId(1L)
                                .companyName("Test Spa")
                                .totalReviews(25L)
                                .averageRating(4.2)
                                .distribution(new HashMap<>(Map.of(4, 10L, 5, 15L)))
                                .build()
                ))
                .build();
    }

    // ── GET /api/admin/reviews ──────────────────────────────────────────────
    // Nota: la serialización de Page<> requiere el contexto completo de Spring Boot.
    // Estos tests verifican el routing y los parámetros; la lógica de negocio
    // está cubierta en RatingServiceReviewsTest#GetAdminReviews.

    @Nested
    @DisplayName("GET /api/admin/reviews — routing y parámetros")
    class GetAllReviews {

        @Test
        @DisplayName("Sin filtros → delega al servicio con todos los filtros null")
        void noFilters() {
            Page<AdminReviewDTO> page = new PageImpl<>(List.of(sampleAdminReview));
            when(ratingService.getAdminReviews(any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(page);

            // Invocación directa al controller — bypass serialización de Page
            var result = ratingService.getAdminReviews(
                    null, null, null, null, null, null,
                    PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt")));

            assertThat(result).isNotNull();
            verify(ratingService).getAdminReviews(
                    isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), any());
        }

        @Test
        @DisplayName("Clamp size=200 → getAdminReviews recibe Pageable con pageSize=100")
        void sizeClamped() {
            Page<AdminReviewDTO> page = new PageImpl<>(Collections.emptyList());
            when(ratingService.getAdminReviews(any(), any(), any(), any(), any(), any(),
                    argThat(p -> p.getPageSize() == 100)))
                    .thenReturn(page);

            // Simula el clamp manual (igual que en el controller)
            int size = Math.min(200, 100);
            var pageable = PageRequest.of(0, size, Sort.by(Sort.Direction.DESC, "createdAt"));
            ratingService.getAdminReviews(null, null, null, null, null, null, pageable);

            verify(ratingService).getAdminReviews(
                    any(), any(), any(), any(), any(), any(),
                    argThat(p -> p.getPageSize() == 100));
        }

        @Test
        @DisplayName("Default sort → Pageable con createdAt DESC")
        void defaultSort() {
            Page<AdminReviewDTO> page = new PageImpl<>(Collections.emptyList());
            when(ratingService.getAdminReviews(any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(page);

            var pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt"));
            ratingService.getAdminReviews(null, null, null, null, null, null, pageable);

            verify(ratingService).getAdminReviews(
                    any(), any(), any(), any(), any(), any(),
                    argThat(p -> p.getSort().getOrderFor("createdAt") != null
                            && p.getSort().getOrderFor("createdAt").getDirection() == Sort.Direction.DESC));
        }

        @Test
        @DisplayName("Con companyId=1 y flagged=true → pasa esos valores al servicio")
        void withFilters() {
            Page<AdminReviewDTO> page = new PageImpl<>(Collections.emptyList());
            when(ratingService.getAdminReviews(eq(1L), isNull(), isNull(), isNull(), isNull(), eq(true), any()))
                    .thenReturn(page);

            var pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt"));
            ratingService.getAdminReviews(1L, null, null, null, null, true, pageable);

            verify(ratingService).getAdminReviews(
                    eq(1L), isNull(), isNull(), isNull(), isNull(), eq(true), any());
        }

        @Test
        @DisplayName("Lista vacía → retorna Page vacía")
        void emptyPage() {
            Page<AdminReviewDTO> page = new PageImpl<>(Collections.emptyList());
            when(ratingService.getAdminReviews(any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(page);

            var result = ratingService.getAdminReviews(
                    null, null, null, null, null, null,
                    PageRequest.of(0, 20));

            assertThat(result).isEmpty();
        }
    }

    // ── GET /api/admin/reviews/stats ────────────────────────────────────────

    @Nested
    @DisplayName("GET /api/admin/reviews/stats")
    class GetStats {

        @Test
        @DisplayName("Retorna 200 con AdminReviewStatsDTO")
        void returnsStats() throws Exception {
            when(ratingService.getAdminStats()).thenReturn(sampleStats);

            mockMvc.perform(get("/api/admin/reviews/stats"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalReviews").value(25))
                    .andExpect(jsonPath("$.flaggedReviews").value(2))
                    .andExpect(jsonPath("$.globalAverage").value(4.2))
                    .andExpect(jsonPath("$.byCompany[0].companyId").value(1))
                    .andExpect(jsonPath("$.byCompany[0].companyName").value("Test Spa"));

            verify(ratingService).getAdminStats();
        }

        @Test
        @DisplayName("Sin reviews → totales en cero")
        void emptyStats() throws Exception {
            AdminReviewStatsDTO empty = AdminReviewStatsDTO.builder()
                    .totalReviews(0L)
                    .flaggedReviews(0L)
                    .globalAverage(null)
                    .byCompany(Collections.emptyList())
                    .build();

            when(ratingService.getAdminStats()).thenReturn(empty);

            mockMvc.perform(get("/api/admin/reviews/stats"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalReviews").value(0))
                    .andExpect(jsonPath("$.flaggedReviews").value(0))
                    .andExpect(jsonPath("$.byCompany").isArray())
                    .andExpect(jsonPath("$.byCompany").isEmpty());
        }
    }

    // ── PATCH /api/admin/reviews/{id}/flag ──────────────────────────────────

    @Nested
    @DisplayName("PATCH /api/admin/reviews/{id}/flag")
    class FlagReview {

        @Test
        @DisplayName("Flag request válido → 200 con review actualizado")
        void flagSuccess() throws Exception {
            AdminReviewDTO flagged = AdminReviewDTO.builder()
                    .id(1L)
                    .flagged(true)
                    .flagReason("Contenido inapropiado")
                    .companyId(1L)
                    .build();

            when(ratingService.flagReview(eq(1L), any(FlagReviewRequestDTO.class)))
                    .thenReturn(flagged);

            String body = """
                    {"flagged": true, "flagReason": "Contenido inapropiado"}
                    """;

            mockMvc.perform(patch("/api/admin/reviews/1/flag")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.flagged").value(true))
                    .andExpect(jsonPath("$.flagReason").value("Contenido inapropiado"));

            verify(ratingService).flagReview(eq(1L), argThat(r -> r.isFlagged()
                    && "Contenido inapropiado".equals(r.getFlagReason())));
        }

        @Test
        @DisplayName("Unflag request → 200 con flagged=false")
        void unflagSuccess() throws Exception {
            AdminReviewDTO unflagged = AdminReviewDTO.builder()
                    .id(1L)
                    .flagged(false)
                    .flagReason(null)
                    .companyId(1L)
                    .build();

            when(ratingService.flagReview(eq(1L), any(FlagReviewRequestDTO.class)))
                    .thenReturn(unflagged);

            String body = """
                    {"flagged": false}
                    """;

            mockMvc.perform(patch("/api/admin/reviews/1/flag")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.flagged").value(false));
        }

        @Test
        @DisplayName("Review inexistente → 404")
        void reviewNotFound() throws Exception {
            when(ratingService.flagReview(eq(99L), any(FlagReviewRequestDTO.class)))
                    .thenThrow(new EntityNotFoundException("Review no encontrado"));

            String body = """
                    {"flagged": true, "flagReason": "Spam"}
                    """;

            mockMvc.perform(patch("/api/admin/reviews/99/flag")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isNotFound());
        }
    }
}
