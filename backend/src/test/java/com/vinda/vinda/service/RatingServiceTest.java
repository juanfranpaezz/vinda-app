package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.rating.CreateRatingRequestDTO;
import com.vinda.vinda.model.dto.rating.RatingResponseDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRatingRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("RatingService")
class RatingServiceTest {

    @Mock private AppointmentRatingRepository ratingRepository;
    @Mock private AppointmentRepository appointmentRepository;

    @InjectMocks
    private RatingService ratingService;

    private UserAccount clientUser;
    private UserAccount tutorUser;
    private UserAccount familyUser;
    private ClientProfile clientProfile;
    private ProfessionalProfile professional;
    private Company company;

    @BeforeEach
    void setUp() {
        clientUser = UserAccount.builder().id(1L).email("client@test.com").build();
        tutorUser = UserAccount.builder().id(2L).email("tutor@test.com").build();
        familyUser = UserAccount.builder().id(3L).email("family@test.com").build();

        clientProfile = ClientProfile.builder().id(1L).fullName("Client Test").userAccount(clientUser).build();
        professional = ProfessionalProfile.builder().id(1L).fullName("Dr. Test").build();
        company = Company.builder().id(1L).name("Test Co").build();
    }

    private Appointment buildCompletedAppointment(int daysAgo) {
        return Appointment.builder()
                .id(100L).company(company).professional(professional)
                .client(clientProfile).status(AppointmentStatus.COMPLETED)
                .date(LocalDate.now().minusDays(daysAgo)).startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(11, 0))
                .build();
    }

    @Nested
    @DisplayName("Autorización")
    class Authorization {

        @Test
        @DisplayName("Cliente que reservó para sí mismo puede calificar")
        void clientCanRate() {
            Appointment apt = buildCompletedAppointment(5);
            CreateRatingRequestDTO req = CreateRatingRequestDTO.builder()
                    .appointmentId(100L).branchRating(4).build();

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(apt));
            when(ratingRepository.existsByAppointmentId(100L)).thenReturn(false);
            when(ratingRepository.save(any())).thenAnswer(inv -> {
                AppointmentRating r = inv.getArgument(0);
                r.setId(1L);
                return r;
            });

            RatingResponseDTO result = ratingService.createRating(req, clientUser);
            assertNotNull(result);
            verify(ratingRepository).save(any());
        }

        @Test
        @DisplayName("Tutor que reservó para familiar puede calificar")
        void tutorCanRate() {
            Appointment apt = buildCompletedAppointment(5);
            apt.setBookedByUser(tutorUser);

            CreateRatingRequestDTO req = CreateRatingRequestDTO.builder()
                    .appointmentId(100L).serviceRating(5).build();

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(apt));
            when(ratingRepository.existsByAppointmentId(100L)).thenReturn(false);
            when(ratingRepository.save(any())).thenAnswer(inv -> {
                AppointmentRating r = inv.getArgument(0);
                r.setId(2L);
                return r;
            });

            RatingResponseDTO result = ratingService.createRating(req, tutorUser);
            assertNotNull(result);
        }

        @Test
        @DisplayName("Familiar con cuenta VINDA vinculada puede calificar")
        void linkedFamilyMemberCanRate() {
            FamilyMember fm = FamilyMember.builder()
                    .id(10L).name("Family Member").linkedUser(familyUser).build();

            Appointment apt = buildCompletedAppointment(5);
            apt.setBookedByUser(tutorUser);
            apt.setBookedForFamilyMember(fm);

            CreateRatingRequestDTO req = CreateRatingRequestDTO.builder()
                    .appointmentId(100L).professionalRating(3).build();

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(apt));
            when(ratingRepository.existsByAppointmentId(100L)).thenReturn(false);
            when(ratingRepository.save(any())).thenAnswer(inv -> {
                AppointmentRating r = inv.getArgument(0);
                r.setId(3L);
                return r;
            });

            RatingResponseDTO result = ratingService.createRating(req, familyUser);
            assertNotNull(result);
        }

        @Test
        @DisplayName("Usuario random no puede calificar")
        void randomUserCannotRate() {
            UserAccount random = UserAccount.builder().id(99L).email("random@test.com").build();
            Appointment apt = buildCompletedAppointment(5);

            CreateRatingRequestDTO req = CreateRatingRequestDTO.builder()
                    .appointmentId(100L).branchRating(4).build();

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(apt));

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> ratingService.createRating(req, random));
            assertTrue(ex.getMessage().contains("Solo quien reservó o asistió"));
        }
    }

    @Nested
    @DisplayName("Límite temporal (30 días)")
    class TemporalLimit {

        @Test
        @DisplayName("Turno de hace 10 días → puede calificar")
        void withinLimit() {
            Appointment apt = buildCompletedAppointment(10);
            CreateRatingRequestDTO req = CreateRatingRequestDTO.builder()
                    .appointmentId(100L).serviceRating(5).build();

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(apt));
            when(ratingRepository.existsByAppointmentId(100L)).thenReturn(false);
            when(ratingRepository.save(any())).thenAnswer(inv -> {
                AppointmentRating r = inv.getArgument(0);
                r.setId(4L);
                return r;
            });

            assertDoesNotThrow(() -> ratingService.createRating(req, clientUser));
        }

        @Test
        @DisplayName("Turno de hace 45 días → rechaza por vencimiento")
        void beyondLimit() {
            Appointment apt = buildCompletedAppointment(45);
            CreateRatingRequestDTO req = CreateRatingRequestDTO.builder()
                    .appointmentId(100L).serviceRating(5).build();

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(apt));

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> ratingService.createRating(req, clientUser));
            assertTrue(ex.getMessage().contains("venció"));
        }
    }

    @Nested
    @DisplayName("Validaciones generales")
    class GeneralValidations {

        @Test
        @DisplayName("Turno no COMPLETED → rechaza")
        void notCompleted() {
            Appointment apt = buildCompletedAppointment(5);
            apt.setStatus(AppointmentStatus.CONFIRMED);

            CreateRatingRequestDTO req = CreateRatingRequestDTO.builder()
                    .appointmentId(100L).branchRating(3).build();

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(apt));

            assertThrows(IllegalStateException.class,
                    () -> ratingService.createRating(req, clientUser));
        }

        @Test
        @DisplayName("Turno ya calificado → rechaza")
        void alreadyRated() {
            Appointment apt = buildCompletedAppointment(5);
            CreateRatingRequestDTO req = CreateRatingRequestDTO.builder()
                    .appointmentId(100L).branchRating(4).build();

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(apt));
            when(ratingRepository.existsByAppointmentId(100L)).thenReturn(true);

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> ratingService.createRating(req, clientUser));
            assertTrue(ex.getMessage().contains("ya fue calificado"));
        }

        @Test
        @DisplayName("Sin ninguna dimensión → rechaza")
        void noDimension() {
            Appointment apt = buildCompletedAppointment(5);
            CreateRatingRequestDTO req = CreateRatingRequestDTO.builder()
                    .appointmentId(100L).build();

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(apt));
            when(ratingRepository.existsByAppointmentId(100L)).thenReturn(false);

            assertThrows(IllegalArgumentException.class,
                    () -> ratingService.createRating(req, clientUser));
        }
    }
}
