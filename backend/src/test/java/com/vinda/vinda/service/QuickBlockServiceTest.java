package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.absence.QuickBlockRequestDTO;
import com.vinda.vinda.model.dto.absence.QuickBlockResponseDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalAbsenceRepository;
import com.vinda.vinda.service.impl.QuickBlockServiceImpl;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("QuickBlockService — F2-3")
class QuickBlockServiceTest {

    @Mock private ProfessionalAbsenceRepository absenceRepository;
    @Mock private AppointmentRepository appointmentRepository;

    @InjectMocks
    private QuickBlockServiceImpl service;

    private ProfessionalProfile professional;
    private Company company;
    private UserAccount profUser;
    private LocalDate futureDate;

    @BeforeEach
    void setUp() {
        profUser = UserAccount.builder().id(1L).email("prof@test.com").fullName("Dr. Test").build();
        professional = ProfessionalProfile.builder().id(10L).fullName("Dr. Test").userAccount(profUser).build();
        company = Company.builder().id(100L).name("Test Company").build();
        futureDate = LocalDate.now().plusDays(3);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // createBlock
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("createBlock")
    class CreateBlock {

        @Test
        @DisplayName("Happy path — crea bloqueo correctamente")
        void happyPath() {
            QuickBlockRequestDTO dto = QuickBlockRequestDTO.builder()
                    .date(futureDate)
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(12, 0))
                    .reason("Reunión personal")
                    .build();

            when(appointmentRepository.findByProfessionalAndDate(professional, futureDate))
                    .thenReturn(List.of());
            when(absenceRepository.save(any(ProfessionalAbsence.class)))
                    .thenAnswer(inv -> {
                        ProfessionalAbsence a = inv.getArgument(0);
                        if (a.getId() == null) a.setId(1L);
                        return a;
                    });

            QuickBlockResponseDTO result = service.createBlock(professional, company, dto);

            assertNotNull(result);
            assertEquals(futureDate, result.getDate());
            assertEquals(LocalTime.of(10, 0), result.getStartTime());
            assertEquals(LocalTime.of(12, 0), result.getEndTime());
            assertEquals("Reunión personal", result.getReason());
            verify(absenceRepository).save(argThat(abs ->
                    abs.getAbsenceType() == AbsenceType.QUICK_BLOCK
                            && abs.getStatus() == AbsenceStatus.APPROVED
                            && abs.getCompany().getId().equals(100L)
                            && abs.getProfessional().getId().equals(10L)));
        }

        @Test
        @DisplayName("Rechaza cuando endTime no es posterior a startTime")
        void rejectsInvalidTimeRange() {
            QuickBlockRequestDTO dto = QuickBlockRequestDTO.builder()
                    .date(futureDate)
                    .startTime(LocalTime.of(14, 0))
                    .endTime(LocalTime.of(10, 0))
                    .build();

            assertThrows(IllegalArgumentException.class,
                    () -> service.createBlock(professional, company, dto));
        }

        @Test
        @DisplayName("Rechaza fecha pasada")
        void rejectsPastDate() {
            QuickBlockRequestDTO dto = QuickBlockRequestDTO.builder()
                    .date(LocalDate.now().minusDays(1))
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(12, 0))
                    .build();

            assertThrows(IllegalArgumentException.class,
                    () -> service.createBlock(professional, company, dto));
        }

        @Test
        @DisplayName("Rechaza si hay turno confirmado en solapamiento")
        void rejectsConflictWithConfirmedAppointment() {
            Appointment confirmed = Appointment.builder()
                    .id(50L)
                    .status(AppointmentStatus.CONFIRMED)
                    .startTime(LocalTime.of(11, 0))
                    .endTime(LocalTime.of(12, 0))
                    .build();

            when(appointmentRepository.findByProfessionalAndDate(professional, futureDate))
                    .thenReturn(List.of(confirmed));

            QuickBlockRequestDTO dto = QuickBlockRequestDTO.builder()
                    .date(futureDate)
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(12, 0))
                    .build();

            IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                    () -> service.createBlock(professional, company, dto));
            assertTrue(ex.getMessage().contains("turno confirmado"));
        }

        @Test
        @DisplayName("Permite bloqueo cuando turno existente es CANCELLED (no conflicta)")
        void allowsWhenExistingAppointmentCancelled() {
            Appointment cancelled = Appointment.builder()
                    .id(50L)
                    .status(AppointmentStatus.CANCELLED)
                    .startTime(LocalTime.of(11, 0))
                    .endTime(LocalTime.of(12, 0))
                    .build();

            when(appointmentRepository.findByProfessionalAndDate(professional, futureDate))
                    .thenReturn(List.of(cancelled));
            when(absenceRepository.save(any(ProfessionalAbsence.class)))
                    .thenAnswer(inv -> {
                        ProfessionalAbsence a = inv.getArgument(0);
                        if (a.getId() == null) a.setId(1L);
                        return a;
                    });

            QuickBlockRequestDTO dto = QuickBlockRequestDTO.builder()
                    .date(futureDate)
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(12, 0))
                    .build();

            QuickBlockResponseDTO result = service.createBlock(professional, company, dto);
            assertNotNull(result);
        }

        @Test
        @DisplayName("Multi-tenant — bloqueo se asocia a la empresa correcta")
        void multiTenantIsolation() {
            Company otherCompany = Company.builder().id(200L).name("Other Co").build();

            QuickBlockRequestDTO dto = QuickBlockRequestDTO.builder()
                    .date(futureDate)
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(12, 0))
                    .build();

            when(appointmentRepository.findByProfessionalAndDate(professional, futureDate))
                    .thenReturn(List.of());
            when(absenceRepository.save(any(ProfessionalAbsence.class)))
                    .thenAnswer(inv -> {
                        ProfessionalAbsence a = inv.getArgument(0);
                        if (a.getId() == null) a.setId(1L);
                        return a;
                    });

            service.createBlock(professional, otherCompany, dto);

            verify(absenceRepository).save(argThat(abs ->
                    abs.getCompany().getId().equals(200L)));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // cancelBlock
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("cancelBlock")
    class CancelBlock {

        @Test
        @DisplayName("Happy path — cancela bloqueo correctamente")
        void happyPath() {
            ProfessionalAbsence block = ProfessionalAbsence.builder()
                    .id(1L)
                    .professional(professional)
                    .company(company)
                    .absenceType(AbsenceType.QUICK_BLOCK)
                    .status(AbsenceStatus.APPROVED)
                    .dayPatterns(new ArrayList<>())
                    .build();

            when(absenceRepository.findById(1L)).thenReturn(Optional.of(block));
            when(absenceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            service.cancelBlock(1L, professional, company);

            verify(absenceRepository).save(argThat(abs ->
                    abs.getStatus() == AbsenceStatus.CANCELLED));
        }

        @Test
        @DisplayName("Lanza EntityNotFoundException cuando bloqueo no existe")
        void notFound() {
            when(absenceRepository.findById(999L)).thenReturn(Optional.empty());

            assertThrows(EntityNotFoundException.class,
                    () -> service.cancelBlock(999L, professional, company));
        }

        @Test
        @DisplayName("Rechaza cancelación por profesional equivocado")
        void wrongProfessional() {
            ProfessionalProfile otherProf = ProfessionalProfile.builder().id(99L).build();

            ProfessionalAbsence block = ProfessionalAbsence.builder()
                    .id(1L)
                    .professional(professional)
                    .company(company)
                    .absenceType(AbsenceType.QUICK_BLOCK)
                    .status(AbsenceStatus.APPROVED)
                    .dayPatterns(new ArrayList<>())
                    .build();

            when(absenceRepository.findById(1L)).thenReturn(Optional.of(block));

            assertThrows(IllegalArgumentException.class,
                    () -> service.cancelBlock(1L, otherProf, company));
        }

        @Test
        @DisplayName("Rechaza cancelación por empresa equivocada")
        void wrongCompany() {
            Company otherCompany = Company.builder().id(200L).name("Other Co").build();

            ProfessionalAbsence block = ProfessionalAbsence.builder()
                    .id(1L)
                    .professional(professional)
                    .company(company)
                    .absenceType(AbsenceType.QUICK_BLOCK)
                    .status(AbsenceStatus.APPROVED)
                    .dayPatterns(new ArrayList<>())
                    .build();

            when(absenceRepository.findById(1L)).thenReturn(Optional.of(block));

            assertThrows(IllegalArgumentException.class,
                    () -> service.cancelBlock(1L, professional, otherCompany));
        }

        @Test
        @DisplayName("Rechaza cancelación si no es QUICK_BLOCK")
        void notQuickBlock() {
            ProfessionalAbsence absence = ProfessionalAbsence.builder()
                    .id(1L)
                    .professional(professional)
                    .company(company)
                    .absenceType(AbsenceType.FULL_DAY)
                    .status(AbsenceStatus.APPROVED)
                    .dayPatterns(new ArrayList<>())
                    .build();

            when(absenceRepository.findById(1L)).thenReturn(Optional.of(absence));

            assertThrows(IllegalArgumentException.class,
                    () -> service.cancelBlock(1L, professional, company));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // listBlocks
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("listBlocks")
    class ListBlocks {

        @Test
        @DisplayName("Retorna lista de bloqueos del profesional en la empresa")
        void returnsBlocks() {
            AbsenceDayPattern pattern = AbsenceDayPattern.builder()
                    .dayOfWeek(Weekday.MONDAY)
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(12, 0))
                    .allDay(false)
                    .build();

            ProfessionalAbsence block = ProfessionalAbsence.builder()
                    .id(1L)
                    .professional(professional)
                    .company(company)
                    .startDate(futureDate)
                    .absenceType(AbsenceType.QUICK_BLOCK)
                    .status(AbsenceStatus.APPROVED)
                    .dayPatterns(List.of(pattern))
                    .build();

            when(absenceRepository.findByProfessionalAndCompanyAndAbsenceTypeOrderByStartDateDesc(
                    professional, company, AbsenceType.QUICK_BLOCK))
                    .thenReturn(List.of(block));

            List<QuickBlockResponseDTO> result = service.listBlocks(professional, company);

            assertEquals(1, result.size());
            assertEquals(1L, result.get(0).getId());
            assertEquals(LocalTime.of(10, 0), result.get(0).getStartTime());
        }

        @Test
        @DisplayName("Retorna lista vacía cuando no hay bloqueos")
        void returnsEmptyList() {
            when(absenceRepository.findByProfessionalAndCompanyAndAbsenceTypeOrderByStartDateDesc(
                    professional, company, AbsenceType.QUICK_BLOCK))
                    .thenReturn(List.of());

            List<QuickBlockResponseDTO> result = service.listBlocks(professional, company);

            assertTrue(result.isEmpty());
        }
    }
}
