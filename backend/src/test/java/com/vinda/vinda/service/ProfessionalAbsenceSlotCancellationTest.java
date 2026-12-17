package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.absence.AbsenceResponseDTO;
import com.vinda.vinda.model.dto.absence.CreateAbsenceRequestDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalAbsence;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.AppointmentClientRepository;
import com.vinda.vinda.repository.ProfessionalAbsenceRepository;
import com.vinda.vinda.repository.ProfessionalSubstitutionRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.impl.ProfessionalAbsenceServiceImpl;
import com.vinda.vinda.service.RealTimeNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Professional Absence — Slot Cancellation")
class ProfessionalAbsenceSlotCancellationTest {

    @Mock private ProfessionalAbsenceRepository absenceRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private RealTimeNotificationService realTimeNotificationService;
    @Mock private StrikePolicyRepository strikePolicyRepository;
    @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;
    @Mock private ProfessionalSubstitutionRepository substitutionRepository;
    @Mock private AppointmentClientRepository appointmentClientRepository;
    @Mock private com.vinda.vinda.service.impl.CreditServiceImpl creditService;

    @InjectMocks
    private ProfessionalAbsenceServiceImpl absenceService;

    private ProfessionalProfile professional;
    private Company company;
    private UserAccount ownerUser;
    private LocalDate startDate;
    private LocalDate endDate;

    @BeforeEach
    void setUp() {
        professional = ProfessionalProfile.builder()
                .id(1L).fullName("Dr. Test").build();
        company = Company.builder().id(100L).name("Test Company").build();
        ownerUser = UserAccount.builder().id(2L).email("owner@test.com").build();
        startDate = LocalDate.now().plusDays(5);
        endDate = LocalDate.now().plusDays(10);

        when(absenceRepository.findOverlappingAbsences(any(), any(), any(), any()))
                .thenReturn(List.of());
        when(userRoleAssignmentRepository.findByCompany(any())).thenReturn(List.of());
        lenient().when(substitutionRepository.findActiveSubstitutionForDate(anyLong(), any())).thenReturn(java.util.Optional.empty());
    }

    @Nested
    @DisplayName("registerDirectAbsence — cancelación automática de slots AVAILABLE")
    class RegisterDirectAbsenceSlotCancellation {

        @Test
        @DisplayName("Slots AVAILABLE sin clientes → se cancelan inmediatamente")
        void availableSlotsWithoutClients_areCancelled() {
            Appointment slot1 = buildSlot(10L, AppointmentStatus.AVAILABLE, 0);
            Appointment slot2 = buildSlot(11L, AppointmentStatus.AVAILABLE, 0);

            when(absenceRepository.save(any(ProfessionalAbsence.class)))
                    .thenAnswer(inv -> {
                        ProfessionalAbsence a = inv.getArgument(0);
                        a.setId(1L);
                        return a;
                    });
            when(appointmentRepository.findByProfessionalAndDateBetweenAndStatus(
                    professional, startDate, endDate, AppointmentStatus.AVAILABLE))
                    .thenReturn(List.of(slot1, slot2));

            CreateAbsenceRequestDTO dto = new CreateAbsenceRequestDTO();
            dto.setStartDate(startDate); dto.setEndDate(endDate); dto.setReason("Vacaciones");

            AbsenceResponseDTO result = absenceService.registerDirectAbsence(
                    professional, company, dto, ownerUser);

            assertNotNull(result);

            ArgumentCaptor<Appointment> captor = ArgumentCaptor.forClass(Appointment.class);
            verify(appointmentRepository, atLeast(2)).save(captor.capture());

            List<Appointment> savedSlots = captor.getAllValues();
            assertTrue(savedSlots.stream().allMatch(s -> s.getStatus() == AppointmentStatus.CANCELLED));
            assertTrue(savedSlots.stream().allMatch(s -> s.getCancellationReason() != null));
        }

        @Test
        @DisplayName("Slots AVAILABLE con clientes → NO se cancelan (se manejan via notificación)")
        void availableSlotsWithClients_areNotCancelled() {
            Appointment slotWithClient = buildSlot(10L, AppointmentStatus.AVAILABLE, 1);

            when(absenceRepository.save(any(ProfessionalAbsence.class)))
                    .thenAnswer(inv -> {
                        ProfessionalAbsence a = inv.getArgument(0);
                        a.setId(1L);
                        return a;
                    });
            when(appointmentRepository.findByProfessionalAndDateBetweenAndStatus(
                    professional, startDate, endDate, AppointmentStatus.AVAILABLE))
                    .thenReturn(List.of(slotWithClient));

            CreateAbsenceRequestDTO dto = new CreateAbsenceRequestDTO();
            dto.setStartDate(startDate); dto.setEndDate(endDate); dto.setReason("Conferencia");

            absenceService.registerDirectAbsence(professional, company, dto, ownerUser);

            verify(appointmentRepository, never()).save(slotWithClient);
        }

        @Test
        @DisplayName("Slots CONFIRMED → NO se tocan (se manejan via cron 24h)")
        void confirmedSlots_areNotTouched() {
            when(absenceRepository.save(any(ProfessionalAbsence.class)))
                    .thenAnswer(inv -> {
                        ProfessionalAbsence a = inv.getArgument(0);
                        a.setId(1L);
                        return a;
                    });
            when(appointmentRepository.findByProfessionalAndDateBetweenAndStatus(
                    professional, startDate, endDate, AppointmentStatus.AVAILABLE))
                    .thenReturn(List.of());

            CreateAbsenceRequestDTO dto = new CreateAbsenceRequestDTO();
            dto.setStartDate(startDate); dto.setEndDate(endDate); dto.setReason("Enfermedad");

            absenceService.registerDirectAbsence(professional, company, dto, ownerUser);

            verify(appointmentRepository, never()).save(any(Appointment.class));
        }

        @Test
        @DisplayName("Sin slots en el rango → no se hace nada extra")
        void noSlotsInRange_nothingCancelled() {
            when(absenceRepository.save(any(ProfessionalAbsence.class)))
                    .thenAnswer(inv -> {
                        ProfessionalAbsence a = inv.getArgument(0);
                        a.setId(1L);
                        return a;
                    });
            when(appointmentRepository.findByProfessionalAndDateBetweenAndStatus(
                    professional, startDate, endDate, AppointmentStatus.AVAILABLE))
                    .thenReturn(List.of());

            CreateAbsenceRequestDTO dto = new CreateAbsenceRequestDTO();
            dto.setStartDate(startDate); dto.setEndDate(endDate); dto.setReason("Personal");

            AbsenceResponseDTO result = absenceService.registerDirectAbsence(
                    professional, company, dto, ownerUser);

            assertNotNull(result);
            verify(appointmentRepository, never()).save(any(Appointment.class));
        }
    }

    private Appointment buildSlot(Long id, AppointmentStatus status, int participants) {
        return Appointment.builder()
                .id(id)
                .date(startDate)
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(11, 0))
                .status(status)
                .maxCapacity(5)
                .currentParticipants(participants)
                .professional(professional)
                .build();
    }
}
