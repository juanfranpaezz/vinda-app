package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.rating.AdminReviewDTO;
import com.vinda.vinda.model.dto.rating.AdminReviewStatsDTO;
import com.vinda.vinda.model.dto.rating.FlagReviewRequestDTO;
import com.vinda.vinda.model.dto.rating.PublicReviewDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.AppointmentRatingRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("RatingService — reviews ecosystem (items 2/3/7)")
class RatingServiceReviewsTest {

    @Mock private AppointmentRatingRepository ratingRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private RealTimeNotificationService notificationService;

    @InjectMocks
    private RatingService ratingService;

    private Company company;
    private UserAccount ownerAccount;
    private ClientProfile clientProfile;
    private ProfessionalProfile professional;
    private Appointment appointment;
    private AppointmentRating rating;

    @BeforeEach
    void setUp() {
        ownerAccount = UserAccount.builder().id(10L).email("owner@test.com").build();
        company = Company.builder().id(1L).name("Test Spa").owner(ownerAccount).build();
        clientProfile = ClientProfile.builder().id(5L).fullName("Juan Francisco Pérez").build();
        professional = ProfessionalProfile.builder().id(20L).fullName("Dr. Ana García").build();

        appointment = Appointment.builder()
                .id(100L)
                .company(company)
                .client(clientProfile)
                .professional(professional)
                .build();

        rating = AppointmentRating.builder()
                .id(1L)
                .appointment(appointment)
                .professionalRating(5)
                .reviewText("Excelente atención")
                .verified(true)
                .flagged(false)
                .build();
    }

    // ── anonymizeName ──────────────────────────────────────────────────────────

    @Nested
    @DisplayName("anonymizeName()")
    class AnonymizeName {

        @Test
        @DisplayName("Nombre completo → 'Juan P.'")
        void fullName() {
            assertThat(RatingService.anonymizeName("Juan Pérez")).isEqualTo("Juan P.");
        }

        @Test
        @DisplayName("Tres palabras → primer nombre + inicial del último apellido")
        void threeWordName() {
            assertThat(RatingService.anonymizeName("Juan Francisco Pérez")).isEqualTo("Juan P.");
        }

        @Test
        @DisplayName("Un solo token → retorna tal cual")
        void singleToken() {
            assertThat(RatingService.anonymizeName("Johanna")).isEqualTo("Johanna");
        }

        @Test
        @DisplayName("null → 'Cliente'")
        void nullInput() {
            assertThat(RatingService.anonymizeName(null)).isEqualTo("Cliente");
        }

        @Test
        @DisplayName("blank → 'Cliente'")
        void blankInput() {
            assertThat(RatingService.anonymizeName("   ")).isEqualTo("Cliente");
        }

        @Test
        @DisplayName("empty string → 'Cliente'")
        void emptyInput() {
            assertThat(RatingService.anonymizeName("")).isEqualTo("Cliente");
        }
    }

    // ── getTopReviewsGlobal ───────────────────────────────────────────────────

    @Nested
    @DisplayName("getTopReviewsGlobal()")
    class GetTopReviewsGlobal {

        @Test
        @DisplayName("Retorna lista mapeada a PublicReviewDTO")
        void returnsPublicDTOs() {
            when(ratingRepository.findTopReviewsGlobal(any(Pageable.class)))
                    .thenReturn(List.of(rating));

            List<PublicReviewDTO> result = ratingService.getTopReviewsGlobal(3);

            assertThat(result).hasSize(1);
            PublicReviewDTO dto = result.get(0);
            assertThat(dto.getId()).isEqualTo(1L);
            assertThat(dto.getReviewText()).isEqualTo("Excelente atención");
            assertThat(dto.isVerified()).isTrue();
            assertThat(dto.getCompanyName()).isEqualTo("Test Spa");
            // Nombre anonimizado
            assertThat(dto.getClientDisplayName()).isEqualTo("Juan P.");
        }

        @Test
        @DisplayName("Lista vacía → retorna empty list")
        void emptyList() {
            when(ratingRepository.findTopReviewsGlobal(any(Pageable.class)))
                    .thenReturn(Collections.emptyList());

            List<PublicReviewDTO> result = ratingService.getTopReviewsGlobal(3);

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("Respeta el limit en el PageRequest")
        void respectsLimit() {
            when(ratingRepository.findTopReviewsGlobal(any(Pageable.class)))
                    .thenReturn(Collections.emptyList());

            ratingService.getTopReviewsGlobal(5);

            verify(ratingRepository).findTopReviewsGlobal(PageRequest.of(0, 5));
        }

        @Test
        @DisplayName("Client null → clientDisplayName = 'Cliente'")
        void clientNull() {
            AppointmentRating r = AppointmentRating.builder()
                    .id(2L)
                    .appointment(Appointment.builder().id(200L).company(company).build())
                    .serviceRating(4)
                    .reviewText("Buena experiencia")
                    .build();

            when(ratingRepository.findTopReviewsGlobal(any(Pageable.class))).thenReturn(List.of(r));

            List<PublicReviewDTO> result = ratingService.getTopReviewsGlobal(3);

            assertThat(result.get(0).getClientDisplayName()).isEqualTo("Cliente");
        }
    }

    // ── getTopReviewsByCompany ────────────────────────────────────────────────

    @Nested
    @DisplayName("getTopReviewsByCompany()")
    class GetTopReviewsByCompany {

        @Test
        @DisplayName("Pasa companyId al repositorio")
        void passesCompanyId() {
            when(ratingRepository.findTopReviewsByCompany(eq(1L), any(Pageable.class)))
                    .thenReturn(List.of(rating));

            List<PublicReviewDTO> result = ratingService.getTopReviewsByCompany(1L, 3);

            assertThat(result).hasSize(1);
            verify(ratingRepository).findTopReviewsByCompany(eq(1L), any(Pageable.class));
        }
    }

    // ── getAdminReviews ───────────────────────────────────────────────────────

    @Nested
    @DisplayName("getAdminReviews()")
    class GetAdminReviews {

        @Test
        @DisplayName("Retorna Page<AdminReviewDTO> con datos correctos")
        void returnsAdminDTOPage() {
            Page<AppointmentRating> page = new PageImpl<>(List.of(rating));
            when(ratingRepository.findAllAdminFiltered(
                    any(), any(), any(), any(), any(), any(), any(Pageable.class)))
                    .thenReturn(page);

            Pageable pageable = PageRequest.of(0, 20);
            Page<AdminReviewDTO> result = ratingService.getAdminReviews(
                    null, null, null, null, null, null, pageable);

            assertThat(result.getTotalElements()).isEqualTo(1);
            AdminReviewDTO dto = result.getContent().get(0);
            assertThat(dto.getId()).isEqualTo(1L);
            assertThat(dto.getCompanyId()).isEqualTo(1L);
            assertThat(dto.getCompanyName()).isEqualTo("Test Spa");
            assertThat(dto.isFlagged()).isFalse();
            assertThat(dto.getClientDisplayName()).isEqualTo("Juan P.");
        }

        @Test
        @DisplayName("Pasa filtros correctamente al repositorio")
        void passesFilters() {
            Page<AppointmentRating> page = new PageImpl<>(Collections.emptyList());
            when(ratingRepository.findAllAdminFiltered(
                    eq(1L), eq(3), eq(5), any(), any(), eq(true), any(Pageable.class)))
                    .thenReturn(page);

            Pageable pageable = PageRequest.of(0, 20);
            Page<AdminReviewDTO> result = ratingService.getAdminReviews(
                    1L, 3, 5, null, null, true, pageable);

            assertThat(result).isEmpty();
            verify(ratingRepository).findAllAdminFiltered(
                    eq(1L), eq(3), eq(5), isNull(), isNull(), eq(true), any(Pageable.class));
        }
    }

    // ── flagReview ────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("flagReview()")
    class FlagReview {

        @Test
        @DisplayName("Flag con razón → persiste flagged=true y flagReason")
        void flagWithReason() {
            when(ratingRepository.findById(1L)).thenReturn(Optional.of(rating));
            when(ratingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            FlagReviewRequestDTO req = new FlagReviewRequestDTO();
            req.setFlagged(true);
            req.setFlagReason("Contenido inapropiado");

            AdminReviewDTO result = ratingService.flagReview(1L, req);

            assertThat(result.isFlagged()).isTrue();
            assertThat(result.getFlagReason()).isEqualTo("Contenido inapropiado");
            verify(ratingRepository).save(argThat(r -> r.isFlagged() && "Contenido inapropiado".equals(r.getFlagReason())));
        }

        @Test
        @DisplayName("Unflag → flagReason se limpia a null")
        void unflag() {
            rating.setFlagged(true);
            rating.setFlagReason("Contenido inapropiado");

            when(ratingRepository.findById(1L)).thenReturn(Optional.of(rating));
            when(ratingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            FlagReviewRequestDTO req = new FlagReviewRequestDTO();
            req.setFlagged(false);

            AdminReviewDTO result = ratingService.flagReview(1L, req);

            assertThat(result.isFlagged()).isFalse();
            assertThat(result.getFlagReason()).isNull();
            verify(ratingRepository).save(argThat(r -> !r.isFlagged() && r.getFlagReason() == null));
        }

        @Test
        @DisplayName("Review inexistente → EntityNotFoundException")
        void notFound() {
            when(ratingRepository.findById(99L)).thenReturn(Optional.empty());

            FlagReviewRequestDTO req = new FlagReviewRequestDTO();
            req.setFlagged(true);

            assertThrows(EntityNotFoundException.class,
                    () -> ratingService.flagReview(99L, req));
        }
    }

    // ── sendNegativeReviewAlertIfNeeded ───────────────────────────────────────

    @Nested
    @DisplayName("sendNegativeReviewAlertIfNeeded() — via createRating")
    class NegativeReviewAlert {

        private Appointment buildCompletedApt() {
            return Appointment.builder()
                    .id(200L)
                    .company(company)
                    .client(clientProfile)
                    .professional(professional)
                    .status(com.vinda.vinda.model.enums.AppointmentStatus.COMPLETED)
                    .date(java.time.LocalDate.now().minusDays(2))
                    .startTime(java.time.LocalTime.of(10, 0))
                    .endTime(java.time.LocalTime.of(11, 0))
                    .build();
        }

        @Test
        @DisplayName("Rating positivo (>=4) → NO envía alerta")
        void positiveRating_noAlert() {
            Appointment apt = buildCompletedApt();

            var req = com.vinda.vinda.model.dto.rating.CreateRatingRequestDTO.builder()
                    .appointmentId(200L)
                    .professionalRating(4)
                    .build();

            when(appointmentRepository.findById(200L)).thenReturn(Optional.of(apt));
            when(ratingRepository.existsByAppointmentId(200L)).thenReturn(false);
            when(ratingRepository.save(any())).thenAnswer(inv -> {
                AppointmentRating r = inv.getArgument(0);
                r.setId(5L);
                return r;
            });

            UserAccount user = UserAccount.builder().id(5L).build();
            apt.getClient().setUserAccount(user);

            ratingService.createRating(req, user);

            verify(notificationService, never()).createAndSendNotification(any(), any(), any());
        }

        @Test
        @DisplayName("Rating negativo (<=2) → envía NEGATIVE_REVIEW_ALERT al owner")
        void negativeRating_sendsAlert() {
            Appointment apt = buildCompletedApt();

            var req = com.vinda.vinda.model.dto.rating.CreateRatingRequestDTO.builder()
                    .appointmentId(200L)
                    .professionalRating(1)
                    .build();

            when(appointmentRepository.findById(200L)).thenReturn(Optional.of(apt));
            when(ratingRepository.existsByAppointmentId(200L)).thenReturn(false);
            when(ratingRepository.save(any())).thenAnswer(inv -> {
                AppointmentRating r = inv.getArgument(0);
                r.setId(6L);
                r.setProfessionalRating(1);
                return r;
            });

            UserAccount user = UserAccount.builder().id(5L).build();
            apt.getClient().setUserAccount(user);

            ratingService.createRating(req, user);

            verify(notificationService).createAndSendNotification(
                    eq(ownerAccount),
                    eq(NotificationType.NEGATIVE_REVIEW_ALERT),
                    any());
        }

        @Test
        @DisplayName("Rating negativo pero company sin owner → no lanza excepción")
        void negativeRating_noOwner_noException() {
            Company companyNoOwner = Company.builder().id(2L).name("Sin Owner").build();
            Appointment apt = Appointment.builder()
                    .id(300L)
                    .company(companyNoOwner)
                    .client(clientProfile)
                    .professional(professional)
                    .status(com.vinda.vinda.model.enums.AppointmentStatus.COMPLETED)
                    .date(java.time.LocalDate.now().minusDays(1))
                    .startTime(java.time.LocalTime.of(9, 0))
                    .endTime(java.time.LocalTime.of(10, 0))
                    .build();

            var req = com.vinda.vinda.model.dto.rating.CreateRatingRequestDTO.builder()
                    .appointmentId(300L)
                    .branchRating(2)
                    .build();

            when(appointmentRepository.findById(300L)).thenReturn(Optional.of(apt));
            when(ratingRepository.existsByAppointmentId(300L)).thenReturn(false);
            when(ratingRepository.save(any())).thenAnswer(inv -> {
                AppointmentRating r = inv.getArgument(0);
                r.setId(7L);
                r.setBranchRating(2);
                return r;
            });

            UserAccount user = UserAccount.builder().id(5L).build();
            apt.getClient().setUserAccount(user);

            assertDoesNotThrow(() -> ratingService.createRating(req, user));
            verify(notificationService, never()).createAndSendNotification(any(), any(), any());
        }
    }
}
