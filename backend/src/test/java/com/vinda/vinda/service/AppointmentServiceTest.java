package com.vinda.vinda.service;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.appointment.MarkAppointmentPaymentRequestDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.command.AppointmentCommand;
import com.vinda.vinda.service.command.AppointmentCommandFactory;
import com.vinda.vinda.service.impl.AppointmentServiceImpl;
import com.vinda.vinda.service.impl.BookingModeValidationService;
import com.vinda.vinda.service.impl.CreditServiceImpl;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.service.validator.AppointmentValidator;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios para AppointmentServiceImpl.
 *
 * Cubre los métodos más críticos del servicio de turnos:
 * - findById
 * - updatePayment
 * - cancelAppointment
 * - joinAppointment (capacidad, duplicados, strikes, bloqueo)
 * - leaveAppointment
 * - hasAvailableCapacity / getCurrentParticipants
 * - getAppointmentById (control de acceso)
 * - getAppointmentsByProfessionalAndDate (filtro PENDING_PROFESSIONAL_APPROVAL)
 * - createAppointment (strike limit → PENDING_APPROVAL)
 * - Multi-tenant (companyId en appointment)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AppointmentServiceImpl — Tests unitarios")
class AppointmentServiceTest {

    // ── Repositorios ──────────────────────────────────────────────────────────
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AppointmentClientRepository appointmentClientRepository;
    @Mock private FamilyMemberRepository familyMemberRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private BranchRepository branchRepository;

    // ── Servicios colaboradores ───────────────────────────────────────────────
    @Mock private AppointmentValidator appointmentValidator;
    @Mock private AppointmentMapper appointmentMapper;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private AppointmentCommandFactory commandFactory;
    @Mock private BusinessMetricsService businessMetricsService;
    @Mock private StrikeService strikeService;
    @Mock private EmergencyBookingService emergencyBookingService;
    @Mock private ProfessionalAbsenceService professionalAbsenceService;
    @Mock private HolidayService holidayService;
    @Mock private ClientBlockService clientBlockService;
    @Mock private BookingModeValidationService bookingModeValidationService;
    @Mock private CreditServiceImpl creditService;
    @Mock private PlanLimitService planLimitService;
    @Mock private com.vinda.vinda.service.EntitlementService entitlementService;
    // Q5=A (2026-05-27): createDynamicAppointment resuelve la duración efectiva vía este service.
    // Sin el @Mock, @InjectMocks lo deja null → NPE al calcular endAt en TODOS los tests de
    // createDynamicAppointment. Stub por test devuelve la duración esperada (global o override).
    @Mock private com.vinda.vinda.service.DynamicSlotsService dynamicSlotsService;

    @InjectMocks
    private AppointmentServiceImpl service;

    // ── Fixtures ──────────────────────────────────────────────────────────────
    private Company company;
    private ProfessionalProfile professional;
    private ClientProfile client;
    private Service svc;
    private Appointment baseAppointment;
    private AppointmentResponseDTO baseDTO;

    @BeforeEach
    void setUp() {
        company = Company.builder()
                .id(1L).name("Test Company")
                .isActive(true).isTemporarilyClosed(false)
                .build();

        professional = ProfessionalProfile.builder()
                .id(10L).fullName("Dr. Test").build();

        client = ClientProfile.builder()
                .id(20L).fullName("Cliente Test")
                .userAccount(UserAccount.builder().id(50L).fullName("Cliente Test").build())
                .build();

        svc = Service.builder()
                .id(5L).name("Consulta")
                .company(company)
                .durationMinutes(60)
                .maxCapacity(1)
                .isActive(true)
                .build();

        baseAppointment = Appointment.builder()
                .id(100L)
                .date(LocalDate.now().plusDays(3))
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(11, 0))
                .status(AppointmentStatus.AVAILABLE)
                .modality(AppointmentModality.IN_PERSON)
                .maxCapacity(1)
                .currentParticipants(0)
                .company(company)
                .service(svc)
                .professional(professional)
                .isActive(true)
                .build();

        baseDTO = new AppointmentResponseDTO();
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  findById
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("findById")
    class FindByIdTests {

        @Test
        @DisplayName("ID existente → retorna appointment")
        void findById_existingId_returnsAppointment() {
            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(baseAppointment));

            Appointment result = service.findById(100L);

            assertThat(result.getId()).isEqualTo(100L);
            verify(appointmentRepository).findById(100L);
        }

        @Test
        @DisplayName("ID inexistente → EntityNotFoundException")
        void findById_missingId_throwsEntityNotFoundException() {
            when(appointmentRepository.findById(999L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.findById(999L))
                    .isInstanceOf(EntityNotFoundException.class);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  updatePayment
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("updatePayment")
    class UpdatePaymentTests {

        @Test
        @DisplayName("paid=true con método válido → persiste pago")
        void updatePayment_paidTrueValidMethod_savesPayment() {
            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    true, "CASH", BigDecimal.valueOf(3000), null); // paymentType=null → PAGO-01 legacy (pago único)

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            AppointmentResponseDTO result = service.updatePayment(100L, dto, company);

            assertNotNull(result);
            assertTrue(baseAppointment.getIsPaid());
            assertNotNull(baseAppointment.getManualPaymentMethod());
            verify(appointmentRepository).save(baseAppointment);
        }

        @Test
        @DisplayName("paid=true sin paymentMethod → BadRequestException")
        void updatePayment_paidTrueNoMethod_throwsBadRequest() {
            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    true, null, null, null); // paymentType=null → PAGO-01 legacy

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));

            assertThatThrownBy(() -> service.updatePayment(100L, dto, company))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("paymentMethod");
        }

        @Test
        @DisplayName("paid=true con método inválido → BadRequestException")
        void updatePayment_paidTrueInvalidMethod_throwsBadRequest() {
            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    true, "BITCOIN", null, null); // paymentType=null → PAGO-01 legacy

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));

            assertThatThrownBy(() -> service.updatePayment(100L, dto, company))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("paymentMethod inválido");
        }

        @Test
        @DisplayName("paid=false → limpia datos de pago")
        void updatePayment_paidFalse_clearsPaymentData() {
            baseAppointment.setIsPaid(true);

            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    false, null, null, null); // paymentType=null → PAGO-01 legacy (desmarcar pago)

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.updatePayment(100L, dto, company);

            assertFalse(baseAppointment.getIsPaid());
            assertNull(baseAppointment.getManualPaymentMethod());
            assertNull(baseAppointment.getPaidAmount());
            assertNull(baseAppointment.getPaidAt());
        }

        @Test
        @DisplayName("Appointment inexistente → EntityNotFoundException")
        void updatePayment_notFound_throwsEntityNotFoundException() {
            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    true, "CASH", null, null); // paymentType=null → PAGO-01 legacy

            when(appointmentRepository.findByIdAndCompany(999L, company)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updatePayment(999L, dto, company))
                    .isInstanceOf(EntityNotFoundException.class);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  cancelAppointment (via CommandFactory)
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("cancelAppointment")
    class CancelAppointmentTests {

        @Test
        @DisplayName("Cancelación exitosa → delega al comando y publica evento")
        void cancelAppointment_success_delegatesToCommandAndPublishesEvent() throws Exception {
            AppointmentCommand cancelCommand = mock(AppointmentCommand.class);
            doReturn(baseDTO).when(cancelCommand).execute();
            when(cancelCommand.getAppointment()).thenReturn(baseAppointment);
            when(commandFactory.createCancelCommand(100L, "Motivo", com.vinda.vinda.model.enums.AppointmentActor.CLIENT))
                    .thenReturn(cancelCommand);

            AppointmentResponseDTO result = service.cancelAppointment(100L, "Motivo", com.vinda.vinda.model.enums.AppointmentActor.CLIENT);

            assertNotNull(result);
            verify(cancelCommand).execute();
            verify(eventPublisher).publishEvent(any());
            verify(businessMetricsService).recordAppointmentCancelled(anyString());
        }

        @Test
        @DisplayName("Error en comando → relanza AppointmentOperationException")
        void cancelAppointment_commandThrows_rethrowsWrapped() throws Exception {
            AppointmentCommand cancelCommand = mock(AppointmentCommand.class);
            doThrow(new RuntimeException("DB error")).when(cancelCommand).execute();
            when(commandFactory.createCancelCommand(anyLong(), anyString(), any()))
                    .thenReturn(cancelCommand);

            assertThatThrownBy(() -> service.cancelAppointment(100L, "Motivo", com.vinda.vinda.model.enums.AppointmentActor.CLIENT))
                    .isInstanceOf(com.vinda.vinda.exception.AppointmentOperationException.class);
        }

        @Test
        @DisplayName("Cancelación por profesional → también registra métrica")
        void cancelAppointment_byProfessional_recordsMetric() throws Exception {
            AppointmentCommand cancelCommand = mock(AppointmentCommand.class);
            doReturn(baseDTO).when(cancelCommand).execute();
            when(cancelCommand.getAppointment()).thenReturn(baseAppointment);
            when(commandFactory.createCancelCommand(100L, null, com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL))
                    .thenReturn(cancelCommand);

            service.cancelAppointment(100L, null, com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL);

            verify(businessMetricsService).recordAppointmentCancelled("NO_REASON");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  joinAppointment — capacidad y lógica de participantes
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("joinAppointment — capacidad")
    class JoinAppointmentCapacityTests {

        @Test
        @DisplayName("Turno a capacidad máxima → IllegalStateException")
        void joinAppointment_fullCapacity_throwsException() {
            Appointment fullApt = Appointment.builder()
                    .id(100L)
                    .date(LocalDate.now().plusDays(3))
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(11, 0))
                    .status(AppointmentStatus.CONFIRMED)
                    .maxCapacity(1)
                    .currentParticipants(1)
                    .company(company)
                    .service(svc)
                    .isActive(true)
                    .build();

            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(fullApt));

            assertThatThrownBy(() -> service.joinAppointment(100L, client))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("full capacity");
        }

        @Test
        @DisplayName("Turno grupal con capacidad disponible → cliente se une correctamente")
        void joinAppointment_groupWithCapacity_clientJoins() {
            Appointment groupApt = Appointment.builder()
                    .id(100L)
                    .date(LocalDate.now().plusDays(3))
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(11, 0))
                    .status(AppointmentStatus.CONFIRMED)
                    .maxCapacity(10)
                    .currentParticipants(3)
                    .company(company)
                    .service(svc)
                    .isActive(true)
                    .build();

            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(groupApt));
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(false);
            when(appointmentClientRepository.existsByAppointmentAndClient(groupApt, client)).thenReturn(false);
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(1L).build());
            when(appointmentRepository.save(any())).thenReturn(groupApt);
            doNothing().when(appointmentRepository).flush();
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            AppointmentResponseDTO result = service.joinAppointment(100L, client);

            assertNotNull(result);
            assertThat(groupApt.getCurrentParticipants()).isEqualTo(4);
        }

        @Test
        @DisplayName("Reserva duplicada con empresa sin allowDuplicateBooking → IllegalStateException")
        void joinAppointment_duplicateBookingNotAllowed_throwsException() {
            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(baseAppointment));
            when(professionalAbsenceService.isAbsentAt(any(), any(), any())).thenReturn(false);
            when(clientBlockService.isClientBlocked(client.getId(), company.getId())).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(false);
            when(appointmentClientRepository.existsByAppointmentAndClient(baseAppointment, client)).thenReturn(true);
            // company.allowDuplicateBooking = null (false por defecto)

            assertThatThrownBy(() -> service.joinAppointment(100L, client))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("already joined");
        }

        @Test
        @DisplayName("Cliente bloqueado → BadRequestException")
        void joinAppointment_clientBlocked_throwsBadRequest() {
            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(baseAppointment));
            when(professionalAbsenceService.isAbsentAt(any(), any(), any())).thenReturn(false);
            when(clientBlockService.isClientBlocked(client.getId(), company.getId())).thenReturn(true);

            assertThatThrownBy(() -> service.joinAppointment(100L, client))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("bloqueada");
        }

        @Test
        @DisplayName("Cliente con strikes alcanzados → status PENDING_APPROVAL (no excepción)")
        void joinAppointment_strikeLimit_setsPendingApproval() {
            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(baseAppointment));
            when(professionalAbsenceService.isAbsentAt(any(), any(), any())).thenReturn(false);
            when(clientBlockService.isClientBlocked(client.getId(), company.getId())).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(true);
            when(appointmentClientRepository.existsByAppointmentAndClient(baseAppointment, client)).thenReturn(false);
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(1L).build());
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            doNothing().when(appointmentRepository).flush();
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            AppointmentResponseDTO result = service.joinAppointment(100L, client);

            assertNotNull(result);
            assertThat(baseAppointment.getStatus()).isEqualTo(AppointmentStatus.PENDING_APPROVAL);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  leaveAppointment
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("leaveAppointment")
    class LeaveAppointmentTests {

        @Test
        @DisplayName("Último participante sale → status vuelve a AVAILABLE")
        void leaveAppointment_lastParticipant_statusRevertedToAvailable() {
            Appointment confirmedApt = Appointment.builder()
                    .id(100L)
                    .date(LocalDate.now().plusDays(3))
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(11, 0))
                    .status(AppointmentStatus.CONFIRMED)
                    .maxCapacity(5)
                    .currentParticipants(1)
                    .company(company)
                    .service(svc)
                    .isActive(true)
                    .build();

            AppointmentClient ac = AppointmentClient.builder()
                    .id(1L).appointment(confirmedApt).client(client).build();

            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(confirmedApt));
            when(appointmentClientRepository.findByAppointmentAndClient(confirmedApt, client))
                    .thenReturn(Optional.of(ac));
            when(appointmentRepository.save(any())).thenReturn(confirmedApt);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.leaveAppointment(100L, client);

            assertThat(confirmedApt.getStatus()).isEqualTo(AppointmentStatus.AVAILABLE);
            assertThat(confirmedApt.getCurrentParticipants()).isEqualTo(0);
        }

        @Test
        @DisplayName("Cliente no está en el turno → EntityNotFoundException")
        void leaveAppointment_clientNotInAppointment_throwsEntityNotFoundException() {
            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(baseAppointment));
            when(appointmentClientRepository.findByAppointmentAndClient(baseAppointment, client))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.leaveAppointment(100L, client))
                    .isInstanceOf(EntityNotFoundException.class);
        }

        @Test
        @DisplayName("No es el último → status no cambia a AVAILABLE")
        void leaveAppointment_notLastParticipant_statusUnchanged() {
            Appointment groupApt = Appointment.builder()
                    .id(100L)
                    .date(LocalDate.now().plusDays(3))
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(11, 0))
                    .status(AppointmentStatus.CONFIRMED)
                    .maxCapacity(5)
                    .currentParticipants(3)
                    .company(company)
                    .service(svc)
                    .isActive(true)
                    .build();

            AppointmentClient ac = AppointmentClient.builder()
                    .id(1L).appointment(groupApt).client(client).build();

            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(groupApt));
            when(appointmentClientRepository.findByAppointmentAndClient(groupApt, client))
                    .thenReturn(Optional.of(ac));
            when(appointmentRepository.save(any())).thenReturn(groupApt);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.leaveAppointment(100L, client);

            assertThat(groupApt.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
            assertThat(groupApt.getCurrentParticipants()).isEqualTo(2);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  hasAvailableCapacity / getCurrentParticipants
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("hasAvailableCapacity y getCurrentParticipants")
    class CapacityCheckTests {

        @Test
        @DisplayName("Hay capacidad disponible → retorna true")
        void hasAvailableCapacity_withSpace_returnsTrue() {
            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(baseAppointment));

            assertTrue(service.hasAvailableCapacity(100L));
        }

        @Test
        @DisplayName("Turno lleno → retorna false")
        void hasAvailableCapacity_fullAppointment_returnsFalse() {
            baseAppointment.setCurrentParticipants(1); // maxCapacity=1

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(baseAppointment));

            assertFalse(service.hasAvailableCapacity(100L));
        }

        @Test
        @DisplayName("getCurrentParticipants → retorna el contador correcto")
        void getCurrentParticipants_returnsCorrectCount() {
            baseAppointment.setCurrentParticipants(5);
            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(baseAppointment));

            assertThat(service.getCurrentParticipants(100L)).isEqualTo(5);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  getAppointmentById — control de acceso
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("getAppointmentById — control de acceso")
    class GetAppointmentByIdAccessTests {

        @Test
        @DisplayName("Profesional propietario → acceso concedido")
        void getAppointmentById_ownerProfessional_returnsDTO() {
            baseAppointment.setProfessional(professional);
            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(baseAppointment));
            when(appointmentMapper.toDTO(baseAppointment)).thenReturn(baseDTO);

            AppointmentResponseDTO result = service.getAppointmentById(100L, professional, null);

            assertNotNull(result);
        }

        @Test
        @DisplayName("Cliente con acceso via appointment_clients → acceso concedido")
        void getAppointmentById_clientWithAccess_returnsDTO() {
            baseAppointment.setProfessional(null); // otro profesional
            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(baseAppointment));
            when(appointmentClientRepository.existsByAppointmentAndClient(baseAppointment, client))
                    .thenReturn(true);
            when(appointmentMapper.toDTO(baseAppointment)).thenReturn(baseDTO);

            AppointmentResponseDTO result = service.getAppointmentById(100L, null, client);

            assertNotNull(result);
        }

        @Test
        @DisplayName("Sin acceso → EntityNotFoundException")
        void getAppointmentById_noAccess_throwsEntityNotFoundException() {
            ProfessionalProfile otherProfessional = ProfessionalProfile.builder()
                    .id(99L).fullName("Otro Pro").build();
            baseAppointment.setProfessional(otherProfessional);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(baseAppointment));
            when(appointmentClientRepository.existsByAppointmentAndClient(baseAppointment, client))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.getAppointmentById(100L, null, client))
                    .isInstanceOf(EntityNotFoundException.class);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  getAppointmentsByProfessionalAndDate — filtro PENDING_PROFESSIONAL_APPROVAL
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("getAppointmentsByProfessionalAndDate — filtro de estados")
    class GetAppointmentsByProfessionalAndDateTests {

        @Test
        @DisplayName("Turno PENDING_PROFESSIONAL_APPROVAL se filtra de los resultados")
        void getByProfAndDate_pendingProfApproval_isFiltered() {
            LocalDate date = LocalDate.now().plusDays(1);

            Appointment confirmed = Appointment.builder()
                    .id(1L).date(date).startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(10, 0))
                    .status(AppointmentStatus.CONFIRMED).maxCapacity(1).currentParticipants(1).isActive(true)
                    .build();

            Appointment pendingApproval = Appointment.builder()
                    .id(2L).date(date).startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(11, 0))
                    .status(AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL).maxCapacity(1).currentParticipants(0).isActive(true)
                    .build();

            when(appointmentRepository.findByProfessionalAndDate(professional, date))
                    .thenReturn(List.of(confirmed, pendingApproval));
            when(appointmentMapper.toDTO(confirmed)).thenReturn(baseDTO);

            List<AppointmentResponseDTO> results =
                    service.getAppointmentsByProfessionalAndDate(professional, date);

            assertThat(results).hasSize(1);
            // Verifica que el PENDING_PROFESSIONAL_APPROVAL no mapeó
            verify(appointmentMapper, never()).toDTO(pendingApproval);
        }

        @Test
        @DisplayName("Todos los estados normales se incluyen en los resultados")
        void getByProfAndDate_normalStatuses_allIncluded() {
            LocalDate date = LocalDate.now().plusDays(1);

            Appointment available = Appointment.builder()
                    .id(1L).date(date).startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(10, 0))
                    .status(AppointmentStatus.AVAILABLE).maxCapacity(1).currentParticipants(0).isActive(true)
                    .build();

            Appointment cancelled = Appointment.builder()
                    .id(2L).date(date).startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(11, 0))
                    .status(AppointmentStatus.CANCELLED).maxCapacity(1).currentParticipants(0).isActive(true)
                    .build();

            when(appointmentRepository.findByProfessionalAndDate(professional, date))
                    .thenReturn(List.of(available, cancelled));
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            List<AppointmentResponseDTO> results =
                    service.getAppointmentsByProfessionalAndDate(professional, date);

            assertThat(results).hasSize(2);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  createAppointment — strike limit → PENDING_APPROVAL
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("createAppointment — lógica de strikes")
    class CreateAppointmentStrikeTests {

        @Test
        @DisplayName("Cliente con strike limit y status CONFIRMED → cambia a PENDING_APPROVAL")
        void createAppointment_strikeLimit_changesToPendingApproval() {
            LocalDateTime future = LocalDateTime.now().plusDays(5);

            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(future.toLocalDate()), any()))
                    .thenReturn(false);
            when(holidayService.isHolidayForCompany(future.toLocalDate(), company)).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(true);

            Appointment savedApt = Appointment.builder()
                    .id(101L)
                    .date(future.toLocalDate())
                    .startTime(future.toLocalTime())
                    .endTime(future.plusHours(1).toLocalTime())
                    .status(AppointmentStatus.PENDING_APPROVAL)
                    .service(svc)
                    .maxCapacity(1)
                    .currentParticipants(0)
                    .build();

            when(appointmentRepository.save(any(Appointment.class))).thenAnswer(inv -> {
                Appointment a = inv.getArgument(0);
                // Capturar el status que se pasó al builder
                return savedApt;
            });
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(1L).build());
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.createAppointment(
                    professional, client, svc, future, future.plusHours(1),
                    AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                    com.vinda.vinda.model.enums.AppointmentActor.CLIENT);

            // El save debe haberse llamado con un appointment cuyo status es PENDING_APPROVAL
            verify(appointmentRepository, atLeastOnce()).save(argThat(apt ->
                    apt.getStatus() == AppointmentStatus.PENDING_APPROVAL));
        }

        @Test
        @DisplayName("Cliente sin strikes con status CONFIRMED → mantiene CONFIRMED")
        void createAppointment_noStrikeLimit_keepsConfirmed() {
            LocalDateTime future = LocalDateTime.now().plusDays(5);

            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(future.toLocalDate()), any()))
                    .thenReturn(false);
            when(holidayService.isHolidayForCompany(future.toLocalDate(), company)).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(false);

            Appointment savedApt = Appointment.builder()
                    .id(102L)
                    .date(future.toLocalDate())
                    .startTime(future.toLocalTime())
                    .endTime(future.plusHours(1).toLocalTime())
                    .status(AppointmentStatus.CONFIRMED)
                    .service(svc)
                    .maxCapacity(1)
                    .currentParticipants(0)
                    .build();

            when(appointmentRepository.save(any(Appointment.class))).thenReturn(savedApt);
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(1L).build());
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.createAppointment(
                    professional, client, svc, future, future.plusHours(1),
                    AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                    com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL);

            // El primer save debe recibir un appointment con status CONFIRMED
            verify(appointmentRepository, atLeastOnce()).save(argThat(apt ->
                    apt.getStatus() == AppointmentStatus.CONFIRMED));
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Multi-tenant — companyId en appointment
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Multi-tenant — companyId en appointment")
    class MultiTenantTests {

        @Test
        @DisplayName("El appointment retornado pertenece al company del servicio")
        void createAppointment_appointmentBelongsToCorrectCompany() {
            LocalDateTime future = LocalDateTime.now().plusDays(5);
            Company companyA = Company.builder()
                    .id(10L).name("Company A").isActive(true).isTemporarilyClosed(false).build();

            Service svcA = Service.builder()
                    .id(11L).name("Masajes").company(companyA)
                    .durationMinutes(30).maxCapacity(1).isActive(true)
                    .build();

            ClientProfile clientA = ClientProfile.builder()
                    .id(21L).fullName("Cliente A")
                    .userAccount(UserAccount.builder().id(51L).fullName("Cliente A").build())
                    .build();

            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(future.toLocalDate()), any()))
                    .thenReturn(false);
            when(holidayService.isHolidayForCompany(future.toLocalDate(), companyA)).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(clientA, companyA)).thenReturn(false);

            when(appointmentRepository.save(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(1L).build());
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.createAppointment(
                    professional, clientA, svcA, future, future.plusMinutes(30),
                    AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                    com.vinda.vinda.model.enums.AppointmentActor.CLIENT);

            // Verificar que el appointment guardado referencia el servicio correcto (y su empresa)
            verify(appointmentRepository, atLeastOnce()).save(argThat(apt ->
                    apt.getService() != null && apt.getService().getCompany().getId().equals(10L)));
        }

        @Test
        @DisplayName("findById con ID de otra empresa arroja EntityNotFoundException")
        void findById_wrongCompanyId_throwsEntityNotFoundException() {
            // Con filtro de tenant habilitado el repo retorna vacío para otra empresa
            when(appointmentRepository.findById(999L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.findById(999L))
                    .isInstanceOf(EntityNotFoundException.class);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  saveAndMap
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("saveAndMap")
    class SaveAndMapTests {

        @Test
        @DisplayName("Guarda y mapea el appointment correctamente")
        void saveAndMap_savesAndReturnsDTO() {
            when(appointmentRepository.save(baseAppointment)).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(baseAppointment)).thenReturn(baseDTO);

            AppointmentResponseDTO result = service.saveAndMap(baseAppointment);

            assertNotNull(result);
            verify(appointmentRepository).save(baseAppointment);
            verify(appointmentMapper).toDTO(baseAppointment);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  joinAppointment primer participante — status AVAILABLE → CONFIRMED
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("joinAppointment — primer participante")
    class JoinAppointmentFirstParticipantTests {

        @Test
        @DisplayName("Primer participante en turno AVAILABLE → status cambia a CONFIRMED")
        void joinAppointment_firstParticipant_statusBecomesConfirmed() {
            // Turno con 0 participantes (AVAILABLE)
            Appointment availableApt = Appointment.builder()
                    .id(100L)
                    .date(LocalDate.now().plusDays(3))
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(11, 0))
                    .status(AppointmentStatus.AVAILABLE)
                    .maxCapacity(5)
                    .currentParticipants(0)
                    .company(company)
                    .service(svc)
                    .isActive(true)
                    .build();

            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(availableApt));
            when(clientBlockService.isClientBlocked(client.getId(), company.getId())).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(false);
            when(appointmentClientRepository.existsByAppointmentAndClient(availableApt, client)).thenReturn(false);
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(1L).build());
            when(appointmentRepository.save(any())).thenReturn(availableApt);
            doNothing().when(appointmentRepository).flush();
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.joinAppointment(100L, client);

            // El turno debería haber cambiado a CONFIRMED
            assertThat(availableApt.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Pricing V4 D6.1 (2026-04-28) — EntitlementService gate CREATE_APPOINTMENT
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Pricing V4 — EntitlementService gate CREATE_APPOINTMENT")
    class EntitlementGateTests {

        @Test
        @DisplayName("createAppointment: enforce CREATE_APPOINTMENT se invoca antes de save")
        void createAppointment_callsEnforceBeforeSave() {
            LocalDateTime future = LocalDateTime.now().plusDays(3);

            when(professionalAbsenceService.isAbsentAt(eq(professional), eq(future.toLocalDate()), any()))
                    .thenReturn(false);
            when(holidayService.isHolidayForCompany(future.toLocalDate(), company)).thenReturn(false);
            // clientBlockService.isClientBlocked se invoca en joinAppointment, NO en createAppointment —
            // usar lenient para evitar UnnecessaryStubbing en Mockito strict mode.
            lenient().when(clientBlockService.isClientBlocked(client.getId(), company.getId())).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(false);

            Appointment saved = Appointment.builder()
                    .id(99L)
                    .professional(professional)
                    .date(future.toLocalDate())
                    .startTime(future.toLocalTime())
                    .endTime(future.plusHours(1).toLocalTime())
                    .status(AppointmentStatus.CONFIRMED)
                    .service(svc)
                    .company(company)
                    .maxCapacity(1)
                    .currentParticipants(1)
                    .isActive(true)
                    .build();

            when(appointmentRepository.save(any(Appointment.class))).thenReturn(saved);
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(1L).build());
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.createAppointment(
                    professional, client, svc, future, future.plusHours(1),
                    AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                    com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL);

            // Gate llamado UNA vez con el tipo correcto
            verify(entitlementService, times(1)).enforce(
                    eq(company),
                    eq(com.vinda.vinda.model.enums.EntitlementType.CREATE_APPOINTMENT));
            verify(appointmentRepository, atLeastOnce()).save(any(Appointment.class));
        }

        @Test
        @DisplayName("createAppointment: gate niega → BadRequestException + no save")
        void createAppointment_gateDenied_throwsAndNothingSaves() {
            LocalDateTime future = LocalDateTime.now().plusDays(3);

            // Gate lanza antes de llegar a ausencia/feriado — lenient para evitar UnnecessaryStubbing.
            // El entitlementService.enforce() se invoca antes en el flujo de createAppointment.
            lenient().when(professionalAbsenceService.isAbsentAt(eq(professional), eq(future.toLocalDate()), any()))
                    .thenReturn(false);
            lenient().when(holidayService.isHolidayForCompany(future.toLocalDate(), company)).thenReturn(false);

            doThrow(new BadRequestException(
                    "Tu plan Esencial permite máximo 50 turnos por mes. Actualizá tu plan desde /owner/billing para crear más."))
                    .when(entitlementService).enforce(
                            eq(company),
                            eq(com.vinda.vinda.model.enums.EntitlementType.CREATE_APPOINTMENT));

            assertThatThrownBy(() ->
                    service.createAppointment(
                            professional, client, svc, future, future.plusHours(1),
                            AppointmentStatus.CONFIRMED, AppointmentModality.IN_PERSON,
                            com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("Tu plan")
                    .hasMessageContaining("turnos");

            // Ningún side-effect después del gate denied
            verify(appointmentRepository, never()).save(any(Appointment.class));
            verify(appointmentClientRepository, never()).save(any());
        }

        // ── Wave 2 (2026-05-26) — A-01 fix: gate en createDynamicAppointment ──────

        @Test
        @DisplayName("createDynamicAppointment: enforce CREATE_APPOINTMENT se invoca antes de save")
        void createDynamicAppointment_callsEnforceBeforeSave() {
            // Empresa ESENCIAL con 49 turnos del mes — enforce pasa (no lanza)
            LocalDate futureDate = LocalDate.now().plusDays(3);
            LocalTime futureTime = LocalTime.of(10, 0);
            Branch branch = Branch.builder().id(1L).isVirtual(false).company(company).build();

            when(appointmentRepository.findByProfessionalAndDateForUpdate(professional, futureDate))
                    .thenReturn(List.of());
            when(professionalAbsenceService.isAbsentAt(professional, futureDate, futureTime))
                    .thenReturn(false);
            when(holidayService.isHolidayForCompany(futureDate, company)).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(false);
            // Backward compat (sin override): la duración efectiva = la global del servicio
            when(dynamicSlotsService.resolveEffectiveDurationMinutes(
                    eq(professional.getId()), eq(svc.getId()), eq(futureDate), eq(svc)))
                    .thenReturn(svc.getDurationMinutes());

            Appointment saved = Appointment.builder()
                    .id(101L)
                    .professional(professional)
                    .date(futureDate)
                    .startTime(futureTime)
                    .endTime(futureTime.plusMinutes(60))
                    .status(AppointmentStatus.CONFIRMED)
                    .service(svc)
                    .company(company)
                    .maxCapacity(1)
                    .currentParticipants(0)
                    .isActive(true)
                    .build();

            when(appointmentRepository.save(any(Appointment.class))).thenReturn(saved);
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(2L).build());
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.createDynamicAppointment(
                    professional, client, svc, branch, null,
                    futureDate, futureTime, 0,
                    com.vinda.vinda.model.enums.AppointmentActor.CLIENT);

            // A-01 gate: debe llamarse UNA vez con el tipo correcto
            verify(entitlementService, times(1)).enforce(
                    eq(company),
                    eq(com.vinda.vinda.model.enums.EntitlementType.CREATE_APPOINTMENT));
            verify(appointmentRepository, atLeastOnce()).save(any(Appointment.class));
        }

        @Test
        @DisplayName("createDynamicAppointment: gate niega (turno #51 plan ESENCIAL) → BadRequestException + no save")
        void createDynamicAppointment_gateDenied_esencial51_throwsAndNothingSaves() {
            // Empresa ESENCIAL ha alcanzado el cap de 50 turnos/mes. El turno #51 debe ser rechazado.
            LocalDate futureDate = LocalDate.now().plusDays(3);
            LocalTime futureTime = LocalTime.of(11, 0);
            Branch branch = Branch.builder().id(1L).isVirtual(false).company(company).build();

            // lock pesimista retorna vacío — solo el gate importa en este test
            when(appointmentRepository.findByProfessionalAndDateForUpdate(professional, futureDate))
                    .thenReturn(List.of());

            // A-01 gate lanza con mensaje listo-para-UI (mismo mensaje que createAppointment clásico)
            doThrow(new BadRequestException(
                    "Tu plan Esencial permite máximo 50 turnos por mes. Actualizá tu plan desde /owner/billing para crear más."))
                    .when(entitlementService).enforce(
                            eq(company),
                            eq(com.vinda.vinda.model.enums.EntitlementType.CREATE_APPOINTMENT));

            assertThatThrownBy(() ->
                    service.createDynamicAppointment(
                            professional, client, svc, branch, null,
                            futureDate, futureTime, 0,
                            com.vinda.vinda.model.enums.AppointmentActor.CLIENT))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("Tu plan")
                    .hasMessageContaining("turnos");

            // Revenue gate fired — ningún turno debe persistirse
            verify(appointmentRepository, never()).save(any(Appointment.class));
            verify(appointmentClientRepository, never()).save(any());
        }

        // ── Q5=A (2026-05-27) — override de duración aplicado al CREAR el turno ─────
        // Regresión del bug TIEBREAK_OVERRIDE_DURATION_2026-05-27 §5 / AUDIT_FLUJOS CRITICAL #1:
        // createDynamicAppointment usaba service.getDurationMinutes() global, ignorando el override
        // que el lado lectura SÍ aplica → turno persistido con duración ≠ slot mostrado → sobre-booking.

        @Test
        @DisplayName("createDynamicAppointment: override (30min) ≠ global (60min) → endTime = start + 30min")
        void createDynamicAppointment_conOverride_usaDuracionOverride() {
            LocalDate futureDate = LocalDate.now().plusDays(3);
            LocalTime futureTime = LocalTime.of(9, 0);
            Branch branch = Branch.builder().id(1L).isVirtual(false).company(company).build();

            // svc.durationMinutes = 60 (global). El override per-rule resuelto es 30.
            when(dynamicSlotsService.resolveEffectiveDurationMinutes(
                    eq(professional.getId()), eq(svc.getId()), eq(futureDate), eq(svc)))
                    .thenReturn(30);

            when(appointmentRepository.findByProfessionalAndDateForUpdate(professional, futureDate))
                    .thenReturn(List.of());
            when(professionalAbsenceService.isAbsentAt(professional, futureDate, futureTime))
                    .thenReturn(false);
            when(holidayService.isHolidayForCompany(futureDate, company)).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(false);
            when(appointmentRepository.save(any(Appointment.class)))
                    .thenAnswer(inv -> { Appointment a = inv.getArgument(0); a.setId(201L); return a; });
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(2L).build());
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.createDynamicAppointment(
                    professional, client, svc, branch, null,
                    futureDate, futureTime, 0,
                    com.vinda.vinda.model.enums.AppointmentActor.CLIENT);

            // El appointment persistido debe terminar 30min después del inicio (override), NO 60min (global).
            ArgumentCaptor<Appointment> captor = ArgumentCaptor.forClass(Appointment.class);
            verify(appointmentRepository, atLeastOnce()).save(captor.capture());
            Appointment persisted = captor.getAllValues().get(0);
            assertThat(persisted.getEndTime()).isEqualTo(futureTime.plusMinutes(30));
            assertThat(persisted.getEndTime()).isNotEqualTo(futureTime.plusMinutes(60));

            // El validador de overlap debe recibir el endAt con la duración del override (30min).
            verify(appointmentValidator).validateNoOverlapWithBuffer(
                    eq(professional),
                    eq(LocalDateTime.of(futureDate, futureTime)),
                    eq(LocalDateTime.of(futureDate, futureTime).plusMinutes(30)),
                    isNull(), eq(0));
        }

        @Test
        @DisplayName("createDynamicAppointment: sin override (backward-compat) → endTime = start + global 60min")
        void createDynamicAppointment_sinOverride_usaDuracionGlobal() {
            LocalDate futureDate = LocalDate.now().plusDays(3);
            LocalTime futureTime = LocalTime.of(14, 0);
            Branch branch = Branch.builder().id(1L).isVirtual(false).company(company).build();

            // Sin rule/override (o flag OFF) el resolver devuelve la duración global del servicio (60).
            when(dynamicSlotsService.resolveEffectiveDurationMinutes(
                    eq(professional.getId()), eq(svc.getId()), eq(futureDate), eq(svc)))
                    .thenReturn(svc.getDurationMinutes()); // 60

            when(appointmentRepository.findByProfessionalAndDateForUpdate(professional, futureDate))
                    .thenReturn(List.of());
            when(professionalAbsenceService.isAbsentAt(professional, futureDate, futureTime))
                    .thenReturn(false);
            when(holidayService.isHolidayForCompany(futureDate, company)).thenReturn(false);
            when(strikeService.hasReachedStrikeLimit(client, company)).thenReturn(false);
            when(appointmentRepository.save(any(Appointment.class)))
                    .thenAnswer(inv -> { Appointment a = inv.getArgument(0); a.setId(202L); return a; });
            when(appointmentClientRepository.save(any())).thenReturn(AppointmentClient.builder().id(3L).build());
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.createDynamicAppointment(
                    professional, client, svc, branch, null,
                    futureDate, futureTime, 0,
                    com.vinda.vinda.model.enums.AppointmentActor.CLIENT);

            ArgumentCaptor<Appointment> captor = ArgumentCaptor.forClass(Appointment.class);
            verify(appointmentRepository, atLeastOnce()).save(captor.capture());
            Appointment persisted = captor.getAllValues().get(0);
            // Comportamiento IDÉNTICO al previo al fix: usa la duración global del servicio.
            assertThat(persisted.getEndTime()).isEqualTo(futureTime.plusMinutes(60));
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Sub-G (2026-05-22): EJE E14 paymentType DEPOSIT + REMAINING + confirmManual
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Sub-G — Flujo Laura V1.0 manual confirm + paymentType DEPOSIT/REMAINING")
    class FlujoLauraManualConfirm {

        @Test
        @DisplayName("L1: paymentType=DEPOSIT + paid=true → seteamos campos seña, no toca campos saldo")
        void paymentTypeDepositSetsDepositFieldsOnly() {
            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    true, "MERCADO_PAGO", BigDecimal.valueOf(1500), "DEPOSIT");

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.updatePayment(100L, dto, company);

            // Campos seña poblados — Laura confirma que cliente pagó la seña vía transferencia
            assertThat(baseAppointment.getManualDepositAmount()).isEqualByComparingTo(BigDecimal.valueOf(1500));
            assertThat(baseAppointment.getManualDepositPaidAt()).isNotNull();
            assertThat(baseAppointment.getManualPaymentMethodDeposit()).isNotNull();

            // Campos saldo NO se tocan (sigue pendiente el pago restante)
            assertThat(baseAppointment.getManualRemainingAmount()).isNull();
            assertThat(baseAppointment.getManualRemainingPaidAt()).isNull();
        }

        @Test
        @DisplayName("L2: paymentType=DEPOSIT + paid=false → limpia campos seña solamente")
        void paymentTypeDepositUnpaidClearsDepositFields() {
            // Estado previo: la seña ya estaba marcada como paga
            baseAppointment.setManualDepositAmount(BigDecimal.valueOf(1500));
            baseAppointment.setManualDepositPaidAt(LocalDateTime.now());

            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    false, null, null, "DEPOSIT");

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.updatePayment(100L, dto, company);

            assertThat(baseAppointment.getManualDepositAmount()).isNull();
            assertThat(baseAppointment.getManualDepositPaidAt()).isNull();
            assertThat(baseAppointment.getManualPaymentMethodDeposit()).isNull();
        }

        @Test
        @DisplayName("B-02 L1b: paymentType=DEPOSIT + paid=true → isPaid=true (legacy field sync para dashboard/reports)")
        void registerDepositPayment_setsIsPaidTrue() {
            // B-02 fix (2026-05-26): isPaid legacy field debe sincronizarse al registrar DEPOSIT.
            // Sin este assert, el test L1 pasa pero los reports con WHERE isPaid=true no ven la seña.
            baseAppointment.setIsPaid(false); // estado inicial explícito

            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    true, "CASH", BigDecimal.valueOf(5000), "DEPOSIT");

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.updatePayment(100L, dto, company);

            // Campo legacy debe ser true — queries de reporting usan isPaid=true como filtro
            assertThat(baseAppointment.getIsPaid()).isTrue();
            // Campos seña también deben estar poblados (sin regresión)
            assertThat(baseAppointment.getManualDepositAmount()).isEqualByComparingTo(BigDecimal.valueOf(5000));
            assertThat(baseAppointment.getManualDepositPaidAt()).isNotNull();
            assertThat(baseAppointment.getManualPaymentMethodDeposit()).isNotNull();
        }

        @Test
        @DisplayName("B-02 L2b: paymentType=DEPOSIT + paid=false → isPaid=false (limpia legacy field al desmarcar seña)")
        void unmarkDepositPayment_setsIsPaidFalse() {
            // Estado previo: seña marcada como paga + isPaid=true
            baseAppointment.setManualDepositAmount(BigDecimal.valueOf(5000));
            baseAppointment.setManualDepositPaidAt(LocalDateTime.now());
            baseAppointment.setIsPaid(true);

            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    false, null, null, "DEPOSIT");

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.updatePayment(100L, dto, company);

            // isPaid debe volver a false al desmarcar la seña
            assertThat(baseAppointment.getIsPaid()).isFalse();
            // Campos seña limpiados
            assertThat(baseAppointment.getManualDepositAmount()).isNull();
            assertThat(baseAppointment.getManualDepositPaidAt()).isNull();
        }

        @Test
        @DisplayName("L3: paymentType=REMAINING + paid=true → seteamos campos saldo, no toca seña")
        void paymentTypeRemainingSetsRemainingFieldsOnly() {
            // Estado previo: seña ya pagada por separado
            baseAppointment.setManualDepositAmount(BigDecimal.valueOf(1500));
            baseAppointment.setManualDepositPaidAt(LocalDateTime.now().minusHours(2));

            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    true, "CASH", BigDecimal.valueOf(3500), "REMAINING");

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.updatePayment(100L, dto, company);

            // Saldo poblado
            assertThat(baseAppointment.getManualRemainingAmount()).isEqualByComparingTo(BigDecimal.valueOf(3500));
            assertThat(baseAppointment.getManualRemainingPaidAt()).isNotNull();
            assertThat(baseAppointment.getManualPaymentMethodRemaining()).isNotNull();

            // Seña preservada — no fue afectada por este update
            assertThat(baseAppointment.getManualDepositAmount()).isEqualByComparingTo(BigDecimal.valueOf(1500));
            assertThat(baseAppointment.getManualDepositPaidAt()).isNotNull();
        }

        @Test
        @DisplayName("L4: paymentType=null (legacy) → comportamiento PAGO-01 sin tocar campos DEPOSIT/REMAINING")
        void paymentTypeNullKeepsLegacyBehavior() {
            MarkAppointmentPaymentRequestDTO dto = new MarkAppointmentPaymentRequestDTO(
                    true, "TRANSFER", BigDecimal.valueOf(5000), null);

            when(appointmentRepository.findByIdAndCompany(100L, company)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.updatePayment(100L, dto, company);

            // Legacy: pago único en campos base
            assertThat(baseAppointment.getIsPaid()).isTrue();
            assertThat(baseAppointment.getManualPaymentMethod()).isNotNull();
            assertThat(baseAppointment.getPaidAmount()).isEqualByComparingTo(BigDecimal.valueOf(5000));

            // Campos DEPOSIT/REMAINING NO se tocan en modo legacy
            assertThat(baseAppointment.getManualDepositAmount()).isNull();
            assertThat(baseAppointment.getManualRemainingAmount()).isNull();
        }

        @Test
        @DisplayName("L5: confirmManualAppointment PENDING+flag=true → CONFIRMED + flag=false")
        void confirmManualAppointmentMovesToConfirmed() {
            baseAppointment.setStatus(AppointmentStatus.PENDING);
            baseAppointment.setManualPendingConfirm(true);

            // FIX-C (2026-05-22 Agent C): el servicio ahora usa findByIdForUpdate con PESSIMISTIC_WRITE lock
            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.confirmManualAppointment(100L, 1L);

            assertThat(baseAppointment.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
            assertThat(baseAppointment.isManualPendingConfirm()).isFalse();
            verify(appointmentRepository).save(baseAppointment);
        }

        @Test
        @DisplayName("L6: confirmManualAppointment otro tenant → BadRequestException (multi-tenant isolation)")
        void confirmManualAppointmentOtherTenantThrows() {
            baseAppointment.setStatus(AppointmentStatus.PENDING);
            baseAppointment.setManualPendingConfirm(true);
            // baseAppointment pertenece a company id=1; intentamos confirmar como company id=99

            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(baseAppointment));

            assertThatThrownBy(() -> service.confirmManualAppointment(100L, 99L))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("no pertenece");
        }

        @Test
        @DisplayName("L7: confirmManualAppointment turno CONFIRMED → IllegalStateException (no idempotente intencional)")
        void confirmManualAppointmentAlreadyConfirmedThrows() {
            baseAppointment.setStatus(AppointmentStatus.CONFIRMED);
            baseAppointment.setManualPendingConfirm(false);

            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(baseAppointment));

            // Disparar error explícito ayuda al owner: si clickeo "Confirmar" dos veces, recibo
            // mensaje claro "ya está confirmado" en lugar de operación silenciosa engañosa.
            assertThatThrownBy(() -> service.confirmManualAppointment(100L, 1L))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("no está en espera");
        }

        @Test
        @DisplayName("L8: confirmManualAppointment turno PENDING SIN flag manual → IllegalStateException")
        void confirmManualAppointmentPendingWithoutFlagThrows() {
            // Caso: turno está en PENDING por OTRA razón (PENDING_APPROVAL de strikes/emergency)
            // — NO debemos auto-confirmar accidentalmente.
            baseAppointment.setStatus(AppointmentStatus.PENDING);
            baseAppointment.setManualPendingConfirm(false);

            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(baseAppointment));

            assertThatThrownBy(() -> service.confirmManualAppointment(100L, 1L))
                    .isInstanceOf(IllegalStateException.class);
        }

        @Test
        @DisplayName("L9 (FIX-C 2026-05-22): confirmManualAppointment usa lock pesimista — race con scheduler queda atómico")
        void confirmManualAppointmentUsesPessimisticLock() {
            // FIX-C (2026-05-22 Agent C): verifica que el servicio invoca findByIdForUpdate (con @Lock PESSIMISTIC_WRITE)
            // y NO findById simple. La diferencia importa porque:
            // - findById no toma lock → race con PendingManualExpiryScheduler.cancelExpired() es posible
            // - findByIdForUpdate toma SELECT ... FOR UPDATE → la segunda transacción espera commit
            //
            // Race scenario protegido: T1 (owner confirma) y T2 (scheduler auto-cancela) leen ambos PENDING+flag=true.
            // Sin lock, ambos pasan el check de estado y ejecutan save() — last-writer-wins según orden de commit.
            // Con lock, T2 espera a que T1 commit, lee el nuevo estado CONFIRMED, falla con IllegalStateException
            // en su propio check de "PENDING+flag=true" — comportamiento correcto.
            baseAppointment.setStatus(AppointmentStatus.PENDING);
            baseAppointment.setManualPendingConfirm(true);

            when(appointmentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(baseAppointment));
            when(appointmentRepository.save(any())).thenReturn(baseAppointment);
            when(appointmentMapper.toDTO(any())).thenReturn(baseDTO);

            service.confirmManualAppointment(100L, 1L);

            // Verificación crítica: SE LLAMÓ a findByIdForUpdate (con lock), NO a findById
            verify(appointmentRepository).findByIdForUpdate(100L);
            verify(appointmentRepository, never()).findById(100L);
        }
    }
}
