package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.impl.AppointmentServiceImpl;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.service.validator.AppointmentValidator;
import com.vinda.vinda.service.command.AppointmentCommandFactory;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Appointment Booking Validations")
class AppointmentBookingValidationTest {

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AppointmentValidator appointmentValidator;
    @Mock private AppointmentMapper appointmentMapper;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private AppointmentCommandFactory commandFactory;
    @Mock private BusinessMetricsService businessMetricsService;
    @Mock private AppointmentClientRepository appointmentClientRepository;
    @Mock private FamilyMemberRepository familyMemberRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private StrikeService strikeService;
    @Mock private EmergencyBookingService emergencyBookingService;
    @Mock private BranchRepository branchRepository;
    @Mock private ProfessionalAbsenceService professionalAbsenceService;
    @Mock private HolidayService holidayService;
    @Mock private ClientBlockService clientBlockService;
    @Mock private PlanLimitService planLimitService;
    // CP0-D-4 (2026-04-28): AppointmentServiceImpl ahora depende de EntitlementService
    // para el gate CREATE_APPOINTMENT. Sin este mock, @InjectMocks deja el campo null → NPE.
    @Mock private EntitlementService entitlementService;

    @InjectMocks
    private AppointmentServiceImpl appointmentService;

    private Company activeCompany;
    private Company inactiveCompany;
    private Company closedCompany;
    private Company companyWithMaxDays;
    private ProfessionalProfile professional;
    private ClientProfile client;
    private Service service;
    private Service inactiveCompanyService;
    private Service closedCompanyService;

    @BeforeEach
    void setUp() {
        activeCompany = Company.builder()
                .id(1L).name("Active Co").isActive(true).isTemporarilyClosed(false)
                .minHoursBeforeBooking(24).allowEmergencyBooking(false)
                .build();

        inactiveCompany = Company.builder()
                .id(2L).name("Inactive Co").isActive(false).isTemporarilyClosed(false)
                .build();

        closedCompany = Company.builder()
                .id(3L).name("Closed Co").isActive(true).isTemporarilyClosed(true)
                .closureMessage("Vacaciones hasta marzo")
                .build();

        companyWithMaxDays = Company.builder()
                .id(4L).name("Limited Co").isActive(true).isTemporarilyClosed(false)
                .maxDaysBeforeBooking(30).minHoursBeforeBooking(24)
                .build();

        professional = ProfessionalProfile.builder()
                .id(1L).fullName("Dr. Test").build();

        client = ClientProfile.builder()
                .id(1L).fullName("Client Test").build();

        service = Service.builder()
                .id(1L).name("Consulta").company(activeCompany)
                .durationMinutes(60).maxCapacity(1).isActive(true)
                .build();

        inactiveCompanyService = Service.builder()
                .id(2L).name("Consulta").company(inactiveCompany)
                .durationMinutes(60).maxCapacity(1).isActive(true)
                .build();

        closedCompanyService = Service.builder()
                .id(3L).name("Consulta").company(closedCompany)
                .durationMinutes(60).maxCapacity(1).isActive(true)
                .build();
    }

    // ═══════════════════════════════════════════════════════════════════
    //  joinAppointment: isActive + temporarilyClosed + maxDays
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("joinAppointment — validaciones de empresa")
    class JoinAppointmentCompanyValidations {

        @Test
        @DisplayName("Empresa inactiva → rechaza")
        void inactiveCompany_rejectsBooking() {
            Appointment apt = buildAvailableAppointment(inactiveCompany, 5);
            when(appointmentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(apt));

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> appointmentService.joinAppointment(1L, client));
            assertTrue(ex.getMessage().contains("no está activa"));
        }

        @Test
        @DisplayName("Empresa cerrada temporalmente → rechaza con mensaje")
        void temporarilyClosed_rejectsWithMessage() {
            Appointment apt = buildAvailableAppointment(closedCompany, 5);
            when(appointmentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(apt));

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> appointmentService.joinAppointment(1L, client));
            assertTrue(ex.getMessage().contains("COMPANY_TEMPORARILY_CLOSED"));
        }

        @Test
        @DisplayName("maxDaysBeforeBooking excedido → rechaza")
        void maxDaysExceeded_rejectsBooking() {
            Appointment apt = buildAvailableAppointment(companyWithMaxDays, 60);
            apt.setService(service);
            when(appointmentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(apt));

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> appointmentService.joinAppointment(1L, client));
            assertTrue(ex.getMessage().contains("días de anticipación"));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  joinAppointment: validación de ausencia del profesional
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("joinAppointment — ausencia del profesional")
    class JoinAppointmentAbsence {

        @Test
        @DisplayName("Profesional ausente → rechaza booking")
        void absentProfessional_rejectsBooking() {
            Appointment apt = buildAvailableAppointment(activeCompany, 5);
            apt.setProfessional(professional);
            apt.setService(service);
            when(appointmentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(apt));
            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(apt.getDate()), any())).thenReturn(true);

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> appointmentService.joinAppointment(1L, client));
            assertTrue(ex.getMessage().contains("ausencia"));
        }

        @Test
        @DisplayName("Profesional sin ausencia → continúa normalmente")
        void notAbsent_continuesNormally() {
            Appointment apt = buildAvailableAppointment(activeCompany, 5);
            apt.setProfessional(professional);
            apt.setService(service);
            apt.setClient(null);
            when(appointmentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(apt));
            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(apt.getDate()), any())).thenReturn(false);
            when(clientBlockService.isClientBlocked(client.getId(), activeCompany.getId())).thenReturn(false);
            when(appointmentClientRepository.existsByAppointmentAndClient(apt, client)).thenReturn(false);
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(1L).build());
            when(appointmentRepository.save(any())).thenReturn(apt);
            when(appointmentMapper.toDTO(any())).thenReturn(new AppointmentResponseDTO());

            AppointmentResponseDTO result = appointmentService.joinAppointment(1L, client);
            assertNotNull(result);
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  createAppointment: fecha, empresa, ausencia, holiday
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("createAppointment — validaciones")
    class CreateAppointmentValidations {

        @Test
        @DisplayName("Fecha en el pasado → excepción")
        void pastDate_throwsException() {
            LocalDateTime past = LocalDateTime.now().minusDays(1);
            assertThrows(IllegalArgumentException.class,
                    () -> appointmentService.createAppointment(
                            professional, client, service, past, past.plusHours(1),
                            AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                            com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL));
        }

        @Test
        @DisplayName("Empresa inactiva → excepción")
        void inactiveCompany_throwsException() {
            LocalDateTime future = LocalDateTime.now().plusDays(5);
            assertThrows(IllegalStateException.class,
                    () -> appointmentService.createAppointment(
                            professional, client, inactiveCompanyService, future, future.plusHours(1),
                            AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                            com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL));
        }

        @Test
        @DisplayName("Empresa cerrada temporalmente → excepción")
        void temporarilyClosed_throwsException() {
            LocalDateTime future = LocalDateTime.now().plusDays(5);
            assertThrows(IllegalStateException.class,
                    () -> appointmentService.createAppointment(
                            professional, client, closedCompanyService, future, future.plusHours(1),
                            AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                            com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL));
        }

        @Test
        @DisplayName("Profesional ausente → excepción")
        void absentProfessional_throwsException() {
            LocalDateTime future = LocalDateTime.now().plusDays(5);
            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(future.toLocalDate()), any())).thenReturn(true);

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> appointmentService.createAppointment(
                            professional, client, service, future, future.plusHours(1),
                            AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                            com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL));
            assertTrue(ex.getMessage().contains("ausencia"));
        }

        @Test
        @DisplayName("Día feriado para la empresa → excepción")
        void holidayDate_throwsException() {
            LocalDateTime future = LocalDateTime.now().plusDays(5);
            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(future.toLocalDate()), any())).thenReturn(false);
            when(holidayService.isHolidayForCompany(future.toLocalDate(), activeCompany)).thenReturn(true);

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> appointmentService.createAppointment(
                            professional, client, service, future, future.plusHours(1),
                            AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                            com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL));
            assertTrue(ex.getMessage().contains("feriado"));
        }

        @Test
        @DisplayName("Todo válido → crea appointment")
        void allValid_createsAppointment() {
            LocalDateTime future = LocalDateTime.now().plusDays(5);
            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(future.toLocalDate()), any())).thenReturn(false);
            when(holidayService.isHolidayForCompany(future.toLocalDate(), activeCompany)).thenReturn(false);

            Appointment savedApt = Appointment.builder()
                    .id(99L).date(future.toLocalDate())
                    .startTime(future.toLocalTime()).endTime(future.plusHours(1).toLocalTime())
                    .status(AppointmentStatus.CONFIRMED).service(service)
                    .maxCapacity(1).currentParticipants(0)
                    .build();
            when(appointmentRepository.save(any(Appointment.class))).thenReturn(savedApt);
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(1L).build());
            when(appointmentMapper.toDTO(any())).thenReturn(new AppointmentResponseDTO());

            AppointmentResponseDTO result = appointmentService.createAppointment(
                    professional, client, service, future, future.plusHours(1),
                    AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                    com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL);

            assertNotNull(result);
            verify(appointmentRepository, atLeast(1)).save(any(Appointment.class));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  findAvailableAppointmentBySlot: maxDays + ausencia
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("findAvailableAppointmentBySlot — filtros")
    class FindAvailableSlotFilters {

        @Test
        @DisplayName("Slot más allá de maxDaysBeforeBooking → retorna null")
        void beyondMaxDays_returnsNull() {
            Branch branch = Branch.builder()
                    .id(10L).company(companyWithMaxDays).name("Branch Test").build();
            when(branchRepository.findById(10L)).thenReturn(Optional.of(branch));

            Appointment result = appointmentService.findAvailableAppointmentBySlot(
                    1L, 10L, 1L, LocalDate.now().plusDays(60), LocalTime.of(10, 0));

            assertNull(result);
            verify(appointmentRepository, never()).findAvailableBySlot(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("Slot dentro de maxDays → busca normalmente")
        void withinMaxDays_searchesNormally() {
            Branch branch = Branch.builder()
                    .id(10L).company(companyWithMaxDays).name("Branch Test").build();
            when(branchRepository.findById(10L)).thenReturn(Optional.of(branch));
            when(appointmentRepository.findAvailableBySlot(any(), any(), any(), any(), any()))
                    .thenReturn(List.of());

            Appointment result = appointmentService.findAvailableAppointmentBySlot(
                    1L, 10L, 1L, LocalDate.now().plusDays(15), LocalTime.of(10, 0));

            assertNull(result);
            verify(appointmentRepository).findAvailableBySlot(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("Profesional ausente → slot filtrado, retorna null")
        void absentProfessional_filteredOut() {
            LocalDate date = LocalDate.now().plusDays(5);
            Branch branch = Branch.builder()
                    .id(10L).company(activeCompany).name("Branch Test").build();
            Room room = Room.builder().id(1L).name("Room 1").isActive(true).build();

            Appointment apt = Appointment.builder()
                    .id(1L).date(date).startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(11, 0))
                    .status(AppointmentStatus.AVAILABLE).maxCapacity(5).currentParticipants(0)
                    .professional(professional).service(service).room(room).company(activeCompany)
                    .isActive(true)
                    .build();

            when(branchRepository.findById(10L)).thenReturn(Optional.of(branch));
            when(appointmentRepository.findAvailableBySlot(any(), any(), any(), any(), any()))
                    .thenReturn(List.of(apt));
            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(date), any())).thenReturn(true);

            Appointment result = appointmentService.findAvailableAppointmentBySlot(
                    1L, 10L, 1L, date, LocalTime.of(10, 0));

            assertNull(result);
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  #17 — Cero profesionales (alquiler de espacios)
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("#17 — Alquiler de espacios (minProfessionalsRequired = 0)")
    class SpaceRentalMode {

        private Company spaceRentalCompany;
        private Branch spaceRentalBranch;

        @BeforeEach
        void setUpSpaceRental() {
            spaceRentalCompany = Company.builder()
                    .id(10L).name("Cowork Space").isActive(true).isTemporarilyClosed(false)
                    .minProfessionalsRequired(0)
                    .build();
            spaceRentalBranch = Branch.builder()
                    .id(20L).company(spaceRentalCompany).name("Sede Centro").build();
        }

        @Test
        @DisplayName("findAvailableBySlot con minProf=0 usa query sin profesional")
        void spaceRental_usesNoProfessionalQuery() {
            Room room = Room.builder().id(1L).name("Sala A").isActive(true).build();
            LocalDate date = LocalDate.now().plusDays(5);

            Appointment apt = Appointment.builder()
                    .id(100L).date(date).startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(11, 0))
                    .status(AppointmentStatus.AVAILABLE).maxCapacity(1).currentParticipants(0)
                    .professional(null).service(service).room(room).company(spaceRentalCompany)
                    .isActive(true)
                    .build();

            when(branchRepository.findById(20L)).thenReturn(Optional.of(spaceRentalBranch));
            when(appointmentRepository.findAvailableBySlotNoProfessional(any(), any(), any(), any()))
                    .thenReturn(List.of(apt));

            Appointment result = appointmentService.findAvailableAppointmentBySlot(
                    1L, 20L, null, date, LocalTime.of(10, 0));

            assertNotNull(result);
            assertNull(result.getProfessional());
            verify(appointmentRepository).findAvailableBySlotNoProfessional(any(), any(), any(), any());
            verify(appointmentRepository, never()).findAvailableBySlot(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("findAvailableBySlot con minProf=0 y professional null no lanza NPE en log")
        void spaceRental_noNPEinLog() {
            Room room = Room.builder().id(1L).name("Sala A").isActive(true).build();
            LocalDate date = LocalDate.now().plusDays(5);

            Appointment apt = Appointment.builder()
                    .id(101L).date(date).startTime(LocalTime.of(14, 0)).endTime(LocalTime.of(15, 0))
                    .status(AppointmentStatus.AVAILABLE).maxCapacity(1).currentParticipants(0)
                    .professional(null).service(service).room(room).company(spaceRentalCompany)
                    .isActive(true)
                    .build();

            when(branchRepository.findById(20L)).thenReturn(Optional.of(spaceRentalBranch));
            when(appointmentRepository.findAvailableBySlotNoProfessional(any(), any(), any(), any()))
                    .thenReturn(List.of(apt));

            assertDoesNotThrow(() -> appointmentService.findAvailableAppointmentBySlot(
                    1L, 20L, null, date, LocalTime.of(14, 0)));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════════════════════════

    private Appointment buildAvailableAppointment(Company company, int daysFromNow) {
        return Appointment.builder()
                .id(1L).company(company)
                .date(LocalDate.now().plusDays(daysFromNow))
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(11, 0))
                .status(AppointmentStatus.AVAILABLE)
                .maxCapacity(5).currentParticipants(0)
                .build();
    }
}
