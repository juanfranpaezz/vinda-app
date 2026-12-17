package com.vinda.vinda.service.command;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.command.impl.RescheduleAppointmentCommand;
import com.vinda.vinda.service.extractor.ParticipantExtractor;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.service.validator.AppointmentValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("RescheduleAppointmentCommand")
class RescheduleAppointmentCommandTest {

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AppointmentValidator appointmentValidator;
    @Mock private AppointmentMapper appointmentMapper;
    @Mock private ParticipantExtractor participantExtractor;
    @Mock private StrikeService strikeService;

    private Company company;
    private ProfessionalProfile professional;

    @BeforeEach
    void setUp() {
        company = Company.builder()
                .id(1L).name("Test Co").isActive(true).build();
        professional = ProfessionalProfile.builder()
                .id(1L).fullName("Dr. Test")
                .minHoursBeforeChangeOrCancel(2)
                .build();
    }

    @Nested
    @DisplayName("#17 — Reagendar turno sin profesional (alquiler de espacios)")
    class SpaceRentalReschedule {

        @Test
        @DisplayName("Turno sin profesional → se reagenda sin validaciones de profesional")
        void reschedule_noProfessional_succeeds() throws Exception {
            LocalDateTime newStart = LocalDateTime.now().plusDays(3).withHour(14).withMinute(0);
            LocalDateTime newEnd = newStart.plusHours(1);

            Appointment apt = buildSpaceRentalAppointment();
            when(appointmentRepository.findById(1L)).thenReturn(Optional.of(apt));
            when(participantExtractor.extractProfessional(apt)).thenReturn(null);
            when(appointmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(appointmentMapper.toDTO(any())).thenReturn(AppointmentResponseDTO.builder().id(1L).build());

            RescheduleAppointmentCommand cmd = new RescheduleAppointmentCommand(
                    1L, newStart, newEnd, null, com.vinda.vinda.model.enums.AppointmentActor.OWNER,
                    appointmentRepository, appointmentValidator, appointmentMapper,
                    participantExtractor, strikeService);

            AppointmentResponseDTO result = cmd.execute();

            assertNotNull(result);
            verify(appointmentValidator, never()).validateAppointmentCreation(any(), any(), any(), any());
            verify(appointmentValidator, never()).validateBlockedSlot(any(), any(), any());
            verify(appointmentValidator, never()).validateMinimumNotice(any(), any(), any());
        }

        @Test
        @DisplayName("Turno sin profesional reagendado por CLIENT → incrementa changesCount")
        void reschedule_noProfessional_clientIncrementsCount() throws Exception {
            LocalDateTime newStart = LocalDateTime.now().plusDays(3).withHour(14).withMinute(0);
            LocalDateTime newEnd = newStart.plusHours(1);

            Appointment apt = buildSpaceRentalAppointment();
            apt.setChangesCount(1);

            StrikePolicy policy = StrikePolicy.builder().maxChangesBeforeStrike(5).build();

            when(appointmentRepository.findById(1L)).thenReturn(Optional.of(apt));
            when(participantExtractor.extractProfessional(apt)).thenReturn(null);
            when(appointmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(appointmentMapper.toDTO(any())).thenReturn(AppointmentResponseDTO.builder().id(1L).build());
            when(strikeService.getOrCreatePolicy(company)).thenReturn(policy);

            RescheduleAppointmentCommand cmd = new RescheduleAppointmentCommand(
                    1L, newStart, newEnd, null, com.vinda.vinda.model.enums.AppointmentActor.CLIENT,
                    appointmentRepository, appointmentValidator, appointmentMapper,
                    participantExtractor, strikeService);

            cmd.execute();

            assertEquals(2, apt.getChangesCount());
        }
    }

    @Nested
    @DisplayName("Reagendar turno con profesional (flujo estándar)")
    class StandardReschedule {

        @Test
        @DisplayName("Turno con profesional → valida horario y bloqueo del profesional")
        void reschedule_withProfessional_validates() throws Exception {
            LocalDateTime newStart = LocalDateTime.now().plusDays(3).withHour(14).withMinute(0);
            LocalDateTime newEnd = newStart.plusHours(1);

            Appointment apt = buildStandardAppointment();
            StrikePolicy policy = StrikePolicy.builder().maxChangesBeforeStrike(5).build();

            when(appointmentRepository.findById(1L)).thenReturn(Optional.of(apt));
            when(participantExtractor.extractProfessional(apt)).thenReturn(professional);
            when(appointmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(appointmentMapper.toDTO(any())).thenReturn(AppointmentResponseDTO.builder().id(1L).build());
            when(strikeService.getOrCreatePolicy(company)).thenReturn(policy);

            RescheduleAppointmentCommand cmd = new RescheduleAppointmentCommand(
                    1L, newStart, newEnd, null, com.vinda.vinda.model.enums.AppointmentActor.CLIENT,
                    appointmentRepository, appointmentValidator, appointmentMapper,
                    participantExtractor, strikeService);

            cmd.execute();

            verify(appointmentValidator).validateAppointmentCreation(eq(professional), eq(newStart), eq(newEnd), eq(1L));
            verify(appointmentValidator).validateBlockedSlot(eq(professional), eq(newStart), eq(newEnd));
            verify(appointmentValidator).validateMinimumNotice(eq(apt), eq(com.vinda.vinda.model.enums.AppointmentActor.CLIENT), eq(2));
        }
    }

    private Appointment buildSpaceRentalAppointment() {
        return Appointment.builder()
                .id(1L).company(company)
                .date(LocalDate.now().plusDays(5))
                .startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(11, 0))
                .status(AppointmentStatus.CONFIRMED)
                .professional(null)
                .changesCount(0)
                .build();
    }

    private Appointment buildStandardAppointment() {
        return Appointment.builder()
                .id(1L).company(company)
                .date(LocalDate.now().plusDays(5))
                .startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(11, 0))
                .status(AppointmentStatus.CONFIRMED)
                .professional(professional)
                .changesCount(0)
                .build();
    }
}
