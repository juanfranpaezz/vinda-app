package com.vinda.vinda.service;

import com.vinda.vinda.event.AppointmentCreatedEvent;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.command.AppointmentCommandFactory;
import com.vinda.vinda.service.impl.AppointmentServiceImpl;
import com.vinda.vinda.service.impl.BookingModeValidationService;
import com.vinda.vinda.service.impl.CreditServiceImpl;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.service.validator.AppointmentValidator;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests reales de la bifurcación isManualPending del flujo de booking (F-01 / Laura V1.0).
 *
 * Cubre:
 *  1. createDynamicAppointment con manualConfirmationRequired=true → status PENDING + manualPendingConfirm=true
 *  2. createDynamicAppointment sin manual confirmation → status CONFIRMED + manualPendingConfirm=false
 *  3. DTO response tiene coordinatorName / coordinatorWhatsapp cuando la empresa los tiene
 *  4. DTO response NO tiene coordinatorName/coordinatorWhatsapp cuando la empresa los tiene NULL
 *  5. getAppointmentById con viewer CLIENT → prefilledWhatsAppUrl es null (PENTEST-OFF-04)
 *  6. getAppointmentById con viewer CLIENT → coordinatorWhatsapp SÍ se expone (decisión PO Sub-D)
 *  7. createDynamicAppointment con strike limit → status PENDING_APPROVAL (no PENDING manual)
 *  8. createDynamicAppointment en el pasado → IllegalArgumentException (no llega a guardar)
 *  9. AppointmentMapper.toDTO: coordinatorName/coordinatorWhatsapp tomados del company (no del appointment)
 * 10. AppointmentMapper.toDTO: manualPendingConfirm=true cuando Appointment.isManualPendingConfirm()=true
 *
 * Principio: CADA test asserta el contenido real del DTO (fields/values/states),
 * NO solo status 200 ni assertNotNull.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BookingManualConfirmation — bifurcación isManualPending (F-01)")
class BookingManualConfirmationTest {

    // ── Repos ──────────────────────────────────────────────────────────────────
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AppointmentClientRepository appointmentClientRepository;
    @Mock private FamilyMemberRepository familyMemberRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private BranchRepository branchRepository;

    // ── Servicios colaboradores ────────────────────────────────────────────────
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
    @Mock private EntitlementService entitlementService;
    @Mock private com.vinda.vinda.service.DynamicSlotsService dynamicSlotsService;

    @InjectMocks
    private AppointmentServiceImpl service;

    // ── Fixtures compartidos ───────────────────────────────────────────────────
    private ProfessionalProfile professional;
    private ClientProfile client;
    private Service svc;
    private Branch branch;

    /** Company con confirmación manual activada y coordinador "Andy" */
    private Company companyWithManual;
    /** Company normal (sin confirmación manual) */
    private Company companyNoManual;

    private static final LocalDate FUTURE_DATE = LocalDate.now().plusDays(5);
    private static final LocalTime FUTURE_TIME = LocalTime.of(10, 0);

    @BeforeEach
    void setUp() {
        companyWithManual = Company.builder()
                .id(1L).name("Laura Psicóloga")
                .isActive(true).isTemporarilyClosed(false)
                .manualConfirmationRequired(true)
                .coordinatorName("Andy")
                .coordinatorWhatsapp("+5491100000001")
                .postBookingMessage("Te contactamos en 24hs")
                .build();

        companyNoManual = Company.builder()
                .id(2L).name("Turno Directo SRL")
                .isActive(true).isTemporarilyClosed(false)
                .manualConfirmationRequired(false)
                .build();

        professional = ProfessionalProfile.builder()
                .id(10L).fullName("Dra. Laura").build();

        client = ClientProfile.builder()
                .id(20L).fullName("Paciente Test")
                .userAccount(UserAccount.builder().id(50L).fullName("Paciente Test").build())
                .build();

        svc = Service.builder()
                .id(5L).name("Sesión psicología")
                .company(companyWithManual)
                .durationMinutes(50)
                .maxCapacity(1)
                .isActive(true)
                .build();

        branch = Branch.builder()
                .id(3L).name("Sala virtual")
                .isVirtual(true)
                .isActive(true)
                .company(companyWithManual)
                .build();

        // Stub de duración efectiva para createDynamicAppointment (Q5=A fix)
        lenient().when(dynamicSlotsService.resolveEffectiveDurationMinutes(
                anyLong(), anyLong(), any(LocalDate.class), any(Service.class)))
                .thenReturn(50);

        // Stubs de validaciones que normalmente pasan
        lenient().when(professionalAbsenceService.isAbsentAt(any(), any(LocalDate.class), any(LocalTime.class)))
                .thenReturn(false);
        lenient().when(holidayService.isHolidayForCompany(any(LocalDate.class), any(Company.class)))
                .thenReturn(false);
        lenient().doNothing().when(appointmentValidator).validateTimeSlotInSchedule(any(), any(), any());
        lenient().doNothing().when(appointmentValidator).validateBlockedSlot(any(), any(), any());
        lenient().doNothing().when(appointmentValidator).validateNoOverlapWithBuffer(any(), any(), any(), any(), anyInt());
        lenient().doNothing().when(entitlementService).enforce(any(), any());
        lenient().when(strikeService.hasReachedStrikeLimit(any(), any())).thenReturn(false);
    }

    // ════════════════════════════════════════════════════════════════════════════
    // GRUPO 1: status del turno al persistir
    // ════════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Status del appointment al persistir")
    class AppointmentStatusOnSave {

        /**
         * Test crítico F-01: con manualConfirmationRequired=true el appointment se persiste
         * con status=PENDING y manualPendingConfirm=true.
         *
         * Assertion: captura el argumento pasado a appointmentRepository.save() y verifica
         * directamente el estado del objeto — NO solo que save fue llamado.
         */
        @Test
        @DisplayName("manualConfirmationRequired=true → status PENDING + manualPendingConfirm=true en save")
        void createDynamic_manualConfirm_savesAsPendingWithFlag() {
            // Arrange: service de una empresa con manual confirmation
            // (companyWithManual ya tiene manualConfirmationRequired=true)

            ArgumentCaptor<Appointment> saveCaptor = ArgumentCaptor.forClass(Appointment.class);
            Appointment savedAppointment = buildMinimalSavedAppointment(101L, AppointmentStatus.PENDING, true);
            when(appointmentRepository.save(saveCaptor.capture())).thenReturn(savedAppointment);

            AppointmentResponseDTO expectedDto = AppointmentResponseDTO.builder()
                    .id(101L)
                    .status(AppointmentStatus.PENDING)
                    .manualPendingConfirm(true)
                    .coordinatorName("Andy")
                    .coordinatorWhatsapp("+5491100000001")
                    .build();
            when(appointmentMapper.toDTO(any(Appointment.class))).thenReturn(expectedDto);

            // Act
            AppointmentResponseDTO result = service.createDynamicAppointment(
                    professional, client, svc, branch, null,
                    FUTURE_DATE, FUTURE_TIME, 0, AppointmentActor.CLIENT);

            // Assert — el objeto pasado a save tiene exactamente status=PENDING y flag=true
            Appointment captured = saveCaptor.getValue();
            assertThat(captured.getStatus())
                    .as("Empresa con manual confirmation → primer save debe ser PENDING")
                    .isEqualTo(AppointmentStatus.PENDING);
            assertThat(captured.isManualPendingConfirm())
                    .as("manualPendingConfirm debe ser true cuando empresa requiere confirmación manual")
                    .isTrue();

            // Assert también el DTO retornado (capa de serialización)
            assertThat(result.getStatus()).isEqualTo(AppointmentStatus.PENDING);
            assertThat(result.getManualPendingConfirm()).isTrue();
            assertThat(result.getCoordinatorName()).isEqualTo("Andy");
            assertThat(result.getCoordinatorWhatsapp()).isEqualTo("+5491100000001");
        }

        /**
         * Flujo normal (no-Laura): sin manualConfirmationRequired, el turno queda CONFIRMED.
         * manualPendingConfirm=false (default de la entity).
         */
        @Test
        @DisplayName("manualConfirmationRequired=false → status CONFIRMED + manualPendingConfirm=false en save")
        void createDynamic_noManualConfirm_savesAsConfirmedNoFlag() {
            Service svcNormal = Service.builder()
                    .id(6L).name("Masaje")
                    .company(companyNoManual)
                    .durationMinutes(60).maxCapacity(1).isActive(true)
                    .build();

            ArgumentCaptor<Appointment> saveCaptor = ArgumentCaptor.forClass(Appointment.class);
            Appointment savedAppointment = buildMinimalSavedAppointment(102L, AppointmentStatus.CONFIRMED, false);
            when(appointmentRepository.save(saveCaptor.capture())).thenReturn(savedAppointment);

            AppointmentResponseDTO expectedDto = AppointmentResponseDTO.builder()
                    .id(102L)
                    .status(AppointmentStatus.CONFIRMED)
                    .manualPendingConfirm(false)
                    .build();
            when(appointmentMapper.toDTO(any(Appointment.class))).thenReturn(expectedDto);

            AppointmentResponseDTO result = service.createDynamicAppointment(
                    professional, client, svcNormal, branch, null,
                    FUTURE_DATE, FUTURE_TIME, 0, AppointmentActor.CLIENT);

            Appointment captured = saveCaptor.getValue();
            assertThat(captured.getStatus())
                    .as("Sin manual confirmation → primer save debe ser CONFIRMED")
                    .isEqualTo(AppointmentStatus.CONFIRMED);
            assertThat(captured.isManualPendingConfirm())
                    .as("manualPendingConfirm debe ser false cuando empresa NO requiere confirmación manual")
                    .isFalse();

            assertThat(result.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
            assertThat(result.getManualPendingConfirm()).isFalse();
        }

        /**
         * Strike limit tiene prioridad sobre manual confirmation.
         * Cuando el cliente tiene strikes, el status debe ser PENDING_APPROVAL (no PENDING).
         * y manualPendingConfirm debe permanecer false (es un PENDING_APPROVAL, no manual).
         *
         * Regla en código (línea 1363-1380 de AppointmentServiceImpl):
         *   strikes → PENDING_APPROVAL (evaluado primero)
         *   manual confirmation → SOLO si status sigue siendo CONFIRMED
         */
        @Test
        @DisplayName("Strike limit + manualConfirm → PENDING_APPROVAL prevalece, manualPendingConfirm=false")
        void createDynamic_strikeOverridesManualConfirm_savesPendingApprovalNoFlag() {
            when(strikeService.hasReachedStrikeLimit(client, companyWithManual)).thenReturn(true);

            ArgumentCaptor<Appointment> saveCaptor = ArgumentCaptor.forClass(Appointment.class);
            Appointment savedAppointment = buildMinimalSavedAppointment(103L, AppointmentStatus.PENDING_APPROVAL, false);
            when(appointmentRepository.save(saveCaptor.capture())).thenReturn(savedAppointment);

            AppointmentResponseDTO expectedDto = AppointmentResponseDTO.builder()
                    .id(103L)
                    .status(AppointmentStatus.PENDING_APPROVAL)
                    .manualPendingConfirm(false)
                    .build();
            when(appointmentMapper.toDTO(any(Appointment.class))).thenReturn(expectedDto);

            AppointmentResponseDTO result = service.createDynamicAppointment(
                    professional, client, svc, branch, null,
                    FUTURE_DATE, FUTURE_TIME, 0, AppointmentActor.CLIENT);

            Appointment captured = saveCaptor.getValue();
            assertThat(captured.getStatus())
                    .as("Strike limit debe resultar en PENDING_APPROVAL, no en PENDING manual")
                    .isEqualTo(AppointmentStatus.PENDING_APPROVAL);
            assertThat(captured.isManualPendingConfirm())
                    .as("manualPendingConfirm NO debe ser true cuando el pending se debe a strikes")
                    .isFalse();

            assertThat(result.getStatus()).isEqualTo(AppointmentStatus.PENDING_APPROVAL);
            assertThat(result.getManualPendingConfirm()).isFalse();
        }
    }

    // ════════════════════════════════════════════════════════════════════════════
    // GRUPO 2: campos coordinatorName / coordinatorWhatsapp en el DTO
    // ════════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("coordinatorName / coordinatorWhatsapp en el DTO")
    class CoordinatorFieldsInDTO {

        /**
         * Cuando la empresa tiene coordinador configurado, el DTO debe incluirlos.
         * El mapper los toma de company.coordinatorName / company.coordinatorWhatsapp.
         * Test via AppointmentMapper real (no mock) para verificar la lógica del mapper.
         */
        @Test
        @DisplayName("Mapper: coordinatorName/Whatsapp poblados desde company cuando manualConfirm=true")
        void mapper_coordinatorFields_populatedFromCompany() {
            // Usar el mapper real para verificar que lee los campos del company
            AppointmentClientRepository clientRepo = mock(AppointmentClientRepository.class);
            StrikePolicyRepository strikePolicyRepo = mock(StrikePolicyRepository.class);
            when(clientRepo.findByAppointment(any())).thenReturn(List.of());
            when(strikePolicyRepo.findByCompany(any())).thenReturn(Optional.empty());

            AppointmentMapper realMapper = new AppointmentMapper(clientRepo, strikePolicyRepo);

            Appointment appointment = Appointment.builder()
                    .id(200L)
                    .date(FUTURE_DATE)
                    .startTime(FUTURE_TIME)
                    .endTime(FUTURE_TIME.plusMinutes(50))
                    .status(AppointmentStatus.PENDING)
                    .manualPendingConfirm(true)
                    .company(companyWithManual)
                    .service(svc)
                    .maxCapacity(1)
                    .currentParticipants(1)
                    .isActive(true)
                    .build();

            AppointmentResponseDTO dto = realMapper.toDTO(appointment);

            // El DTO debe reflejar exactamente los datos de la empresa
            assertThat(dto.getManualPendingConfirm())
                    .as("manualPendingConfirm debe ser true cuando el appointment tiene el flag")
                    .isTrue();
            assertThat(dto.getCoordinatorName())
                    .as("coordinatorName debe ser 'Andy' (tomado del company)")
                    .isEqualTo("Andy");
            assertThat(dto.getCoordinatorWhatsapp())
                    .as("coordinatorWhatsapp debe ser el número del coordinador de la empresa")
                    .isEqualTo("+5491100000001");
            assertThat(dto.getPostBookingMessage())
                    .as("postBookingMessage debe ser el mensaje de la empresa")
                    .isEqualTo("Te contactamos en 24hs");
        }

        /**
         * Empresa sin manualConfirmation → coordinatorName/Whatsapp son null en el company.
         * El mapper debe retornarlos null en el DTO.
         */
        @Test
        @DisplayName("Mapper: coordinatorName/Whatsapp null cuando company no tiene coordinador")
        void mapper_coordinatorFields_nullWhenCompanyHasNone() {
            AppointmentClientRepository clientRepo = mock(AppointmentClientRepository.class);
            StrikePolicyRepository strikePolicyRepo = mock(StrikePolicyRepository.class);
            when(clientRepo.findByAppointment(any())).thenReturn(List.of());
            when(strikePolicyRepo.findByCompany(any())).thenReturn(Optional.empty());

            AppointmentMapper realMapper = new AppointmentMapper(clientRepo, strikePolicyRepo);

            Service svcNormal = Service.builder()
                    .id(6L).name("Masaje").company(companyNoManual)
                    .durationMinutes(60).maxCapacity(1).isActive(true).build();

            Appointment appointment = Appointment.builder()
                    .id(201L)
                    .date(FUTURE_DATE)
                    .startTime(FUTURE_TIME)
                    .endTime(FUTURE_TIME.plusMinutes(60))
                    .status(AppointmentStatus.CONFIRMED)
                    .manualPendingConfirm(false)
                    .company(companyNoManual)
                    .service(svcNormal)
                    .maxCapacity(1)
                    .currentParticipants(1)
                    .isActive(true)
                    .build();

            AppointmentResponseDTO dto = realMapper.toDTO(appointment);

            assertThat(dto.getManualPendingConfirm())
                    .as("manualPendingConfirm debe ser false para turno CONFIRMED normal")
                    .isFalse();
            assertThat(dto.getCoordinatorName())
                    .as("coordinatorName debe ser null cuando company no tiene coordinador")
                    .isNull();
            assertThat(dto.getCoordinatorWhatsapp())
                    .as("coordinatorWhatsapp debe ser null cuando company no tiene coordinador")
                    .isNull();
        }

        /**
         * Appointment sin company (profesional independiente) → coordinator fields null.
         * No debe NPE.
         */
        @Test
        @DisplayName("Mapper: appointment sin company → coordinator fields null (sin NPE)")
        void mapper_noCompany_coordinatorFieldsNullNoPE() {
            AppointmentClientRepository clientRepo = mock(AppointmentClientRepository.class);
            StrikePolicyRepository strikePolicyRepo = mock(StrikePolicyRepository.class);
            when(clientRepo.findByAppointment(any())).thenReturn(List.of());
            // Lenient: cuando company=null el mapper hace Optional.empty() sin invocar el repo,
            // pero definimos el stub por si el código cambia en el futuro.
            lenient().when(strikePolicyRepo.findByCompany(any())).thenReturn(Optional.empty());

            AppointmentMapper realMapper = new AppointmentMapper(clientRepo, strikePolicyRepo);

            Appointment appointment = Appointment.builder()
                    .id(202L)
                    .date(FUTURE_DATE)
                    .startTime(FUTURE_TIME)
                    .endTime(FUTURE_TIME.plusMinutes(50))
                    .status(AppointmentStatus.CONFIRMED)
                    .company(null) // profesional independiente
                    .maxCapacity(1)
                    .currentParticipants(0)
                    .isActive(true)
                    .build();

            // No debe lanzar NullPointerException
            assertThatCode(() -> realMapper.toDTO(appointment))
                    .doesNotThrowAnyException();

            AppointmentResponseDTO dtoResult = realMapper.toDTO(appointment);
            assertThat(dtoResult.getCoordinatorName()).isNull();
            assertThat(dtoResult.getCoordinatorWhatsapp()).isNull();
        }
    }

    // ════════════════════════════════════════════════════════════════════════════
    // GRUPO 3: seguridad — prefilledWhatsAppUrl nunca llega al cliente
    // ════════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Seguridad: prefilledWhatsAppUrl no llega al CLIENT viewer (PENTEST-OFF-04)")
    class PrefilledWaUrlSecurityTests {

        /**
         * getAppointmentById con viewer=CLIENT (professional=null, client!=null) debe
         * setear prefilledWhatsAppUrl=null antes de retornar el DTO.
         *
         * El DTO sale del mapper con prefilledWhatsAppUrl poblado (wa.me/...) pero el
         * branch CLIENT de getAppointmentById llama dto.setPrefilledWhatsAppUrl(null).
         */
        @Test
        @DisplayName("getAppointmentById viewer=CLIENT → prefilledWhatsAppUrl es null en el DTO retornado")
        void getAppointmentById_clientViewer_prefilledWaUrlIsNull() {
            Appointment appointment = Appointment.builder()
                    .id(300L)
                    .status(AppointmentStatus.CONFIRMED)
                    .company(companyWithManual)
                    .professional(professional)
                    .maxCapacity(1).currentParticipants(1)
                    .isActive(true).build();
            appointment.setClient(client); // FK legacy para compatibilidad

            when(appointmentRepository.findById(300L)).thenReturn(Optional.of(appointment));
            // El cliente tiene acceso via FK legacy
            when(appointmentClientRepository.existsByAppointmentAndClient(appointment, client))
                    .thenReturn(false); // no en appointment_clients
            // fallback: appointment.getClient().getId() == client.getId() → hasAccess=true

            // Mapper devuelve DTO CON prefilledWhatsAppUrl (como si fuera owner)
            AppointmentResponseDTO dtoWithPrivilegedField = AppointmentResponseDTO.builder()
                    .id(300L)
                    .status(AppointmentStatus.CONFIRMED)
                    .prefilledWhatsAppUrl("https://wa.me/5491111111111?text=hola")
                    .coordinatorName("Andy")
                    .coordinatorWhatsapp("+5491100000001")
                    .build();
            when(appointmentMapper.toDTO(appointment)).thenReturn(dtoWithPrivilegedField);

            AppointmentResponseDTO result = service.getAppointmentById(300L, null, client);

            // El campo privilegiado debe ser null — el servicio lo nuleó antes de retornar
            assertThat(result.getPrefilledWhatsAppUrl())
                    .as("prefilledWhatsAppUrl NUNCA debe llegar al CLIENT viewer (PENTEST-OFF-04)")
                    .isNull();

            // coordinatorWhatsapp SÍ se expone al cliente (decisión PO Sub-D 2026-05-22)
            assertThat(result.getCoordinatorWhatsapp())
                    .as("coordinatorWhatsapp SÍ debe llegar al cliente (decisión PO Sub-D)")
                    .isEqualTo("+5491100000001");
        }

        /**
         * stripPrivilegedFieldsForClient() nulifica prefilledWhatsAppUrl pero conserva
         * coordinatorName, coordinatorWhatsapp y postBookingMessage.
         * (Este es el método que ClientController llama antes de retornar al frontend.)
         */
        @Test
        @DisplayName("stripPrivilegedFieldsForClient nulifica prefilledWaUrl y conserva campos coordinator")
        void strip_nullsPrefilledWa_keepsCoordinatorAndPostBookingMessage() {
            AppointmentResponseDTO dto = AppointmentResponseDTO.builder()
                    .id(301L)
                    .status(AppointmentStatus.PENDING)
                    .manualPendingConfirm(true)
                    .prefilledWhatsAppUrl("https://wa.me/5491199999999?text=hola")
                    .coordinatorName("Andy")
                    .coordinatorWhatsapp("+5491100000001")
                    .postBookingMessage("Te llamamos en 24hs para confirmar tu sesión.")
                    .build();

            AppointmentResponseDTO returned = dto.stripPrivilegedFieldsForClient();

            // Fluent: retorna this
            assertThat(returned).isSameAs(dto);

            // prefilledWhatsAppUrl → null (campo del owner para hacer click-to-WA sobre el número del cliente)
            assertThat(dto.getPrefilledWhatsAppUrl())
                    .as("prefilledWhatsAppUrl (URL con teléfono del cliente) debe ser null para el cliente")
                    .isNull();

            // Campos del coordinador de la empresa SÍ son visibles al cliente
            assertThat(dto.getCoordinatorName()).isEqualTo("Andy");
            assertThat(dto.getCoordinatorWhatsapp()).isEqualTo("+5491100000001");
            assertThat(dto.getPostBookingMessage()).isEqualTo("Te llamamos en 24hs para confirmar tu sesión.");

            // manualPendingConfirm se mantiene — el cliente necesita saber que su turno es tentativo
            assertThat(dto.getManualPendingConfirm()).isTrue();
        }
    }

    // ════════════════════════════════════════════════════════════════════════════
    // GRUPO 4: validaciones de input en createDynamicAppointment
    // ════════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Validaciones de input en createDynamicAppointment")
    class CreateDynamicInputValidation {

        /**
         * Turno en el pasado → IllegalArgumentException antes de cualquier persistencia.
         * No debe llamarse a appointmentRepository.save().
         */
        @Test
        @DisplayName("Fecha/hora en el pasado → IllegalArgumentException, sin save en DB")
        void createDynamic_pastDateTime_throwsWithoutSave() {
            LocalDate yesterday = LocalDate.now().minusDays(1);
            LocalTime pastTime = LocalTime.of(9, 0);

            // resolveEffectiveDurationMinutes se llama antes del check de pasado
            // (necesario para calcular endAt en el código)
            when(dynamicSlotsService.resolveEffectiveDurationMinutes(anyLong(), anyLong(), any(), any()))
                    .thenReturn(50);

            assertThatThrownBy(() -> service.createDynamicAppointment(
                    professional, client, svc, branch, null,
                    yesterday, pastTime, 0, AppointmentActor.CLIENT))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("No se pueden crear turnos en el pasado");

            // La validación debe cortar antes de cualquier save
            verify(appointmentRepository, never()).save(any());
        }

        /**
         * Empresa temporalmente cerrada → IllegalStateException.
         * No se persiste el turno.
         */
        @Test
        @DisplayName("Empresa temporalmente cerrada → IllegalStateException, sin save")
        void createDynamic_temporarilyClosed_throwsWithoutSave() {
            Company closedCompany = Company.builder()
                    .id(99L).name("Empresa Cerrada")
                    .isActive(true).isTemporarilyClosed(true)
                    .build();
            Service svcClosed = Service.builder()
                    .id(99L).name("Servicio").company(closedCompany)
                    .durationMinutes(50).maxCapacity(1).isActive(true).build();

            assertThatThrownBy(() -> service.createDynamicAppointment(
                    professional, client, svcClosed, branch, null,
                    FUTURE_DATE, FUTURE_TIME, 0, AppointmentActor.CLIENT))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("La empresa está temporalmente cerrada");

            verify(appointmentRepository, never()).save(any());
        }
    }

    // ════════════════════════════════════════════════════════════════════════════
    // GRUPO 5: shape del response DTO en el flujo PENDING manual (cliente ve turno)
    // ════════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Shape del DTO en flujo PENDING manual (lo que el cliente ve)")
    class PendingManualDTOShape {

        /**
         * El cliente que reserva un turno en flujo manual debe recibir:
         * - status = PENDING
         * - manualPendingConfirm = true
         * - coordinatorName = nombre del coordinador (ej: "Andy")
         * - coordinatorWhatsapp = teléfono del coordinador (E.164)
         * - postBookingMessage = mensaje de la empresa
         * - prefilledWhatsAppUrl = null (se nulifica vía stripPrivilegedFieldsForClient)
         *
         * Este test simula el path completo que el ClientController ejerce:
         *   service.createDynamicAppointment() → dto.stripPrivilegedFieldsForClient()
         */
        @Test
        @DisplayName("Cliente booking manual: DTO tiene status PENDING, coordinatorName/WA, sin prefilledWaUrl")
        void clientBookingManual_dtoHasCorrectShape() {
            ArgumentCaptor<Appointment> saveCaptor = ArgumentCaptor.forClass(Appointment.class);
            Appointment saved = buildMinimalSavedAppointment(400L, AppointmentStatus.PENDING, true);
            when(appointmentRepository.save(saveCaptor.capture())).thenReturn(saved);

            // Simular lo que el mapper real devuelve para un PENDING manual
            AppointmentResponseDTO rawDto = AppointmentResponseDTO.builder()
                    .id(400L)
                    .status(AppointmentStatus.PENDING)
                    .manualPendingConfirm(true)
                    .coordinatorName("Andy")
                    .coordinatorWhatsapp("+5491100000001")
                    .postBookingMessage("Te contactamos en 24hs")
                    .prefilledWhatsAppUrl("https://wa.me/54911XXX?text=hola") // solo para owner
                    .build();
            when(appointmentMapper.toDTO(any(Appointment.class))).thenReturn(rawDto);

            AppointmentResponseDTO result = service.createDynamicAppointment(
                    professional, client, svc, branch, null,
                    FUTURE_DATE, FUTURE_TIME, 0, AppointmentActor.CLIENT);

            // Lo que el servicio retorna (antes de strip en el controller)
            assertThat(result.getId()).isEqualTo(400L);
            assertThat(result.getStatus()).isEqualTo(AppointmentStatus.PENDING);
            assertThat(result.getManualPendingConfirm()).isTrue();
            assertThat(result.getCoordinatorName()).isEqualTo("Andy");
            assertThat(result.getCoordinatorWhatsapp()).isEqualTo("+5491100000001");
            assertThat(result.getPostBookingMessage()).isEqualTo("Te contactamos en 24hs");

            // Simular el strip que ClientController aplica antes de ResponseEntity.ok(...)
            result.stripPrivilegedFieldsForClient();
            assertThat(result.getPrefilledWhatsAppUrl())
                    .as("Después del strip, el cliente no debe ver prefilledWhatsAppUrl")
                    .isNull();

            // Los campos del coordinador siguen intactos post-strip (cliente los necesita para saber
            // quién/cómo lo va a contactar — decisión PO Sub-D 2026-05-22)
            assertThat(result.getCoordinatorName()).isEqualTo("Andy");
            assertThat(result.getCoordinatorWhatsapp()).isEqualTo("+5491100000001");
        }

        /**
         * Diferencia explícita entre PENDING manual y CONFIRMED:
         * - CONFIRMED: manualPendingConfirm=false, coordinatorName puede ser null, sin postBookingMessage
         * - PENDING manual: manualPendingConfirm=true, coordinatorName="Andy", postBookingMessage="Te contactamos..."
         *
         * El frontend usa manualPendingConfirm para decidir qué pantalla mostrar
         * (BookingSuccessTentative vs BookingSuccessConfirmed).
         */
        @Test
        @DisplayName("CONFIRMED vs PENDING: manualPendingConfirm distingue la bifurcación del frontend")
        void confirmedVsPendingManual_manualPendingConfirmDistinguishes() {
            // CONFIRMED DTO
            AppointmentResponseDTO confirmedDto = AppointmentResponseDTO.builder()
                    .id(500L)
                    .status(AppointmentStatus.CONFIRMED)
                    .manualPendingConfirm(false)
                    .coordinatorName(null)
                    .coordinatorWhatsapp(null)
                    .postBookingMessage(null)
                    .build();

            // PENDING manual DTO
            AppointmentResponseDTO pendingDto = AppointmentResponseDTO.builder()
                    .id(501L)
                    .status(AppointmentStatus.PENDING)
                    .manualPendingConfirm(true)
                    .coordinatorName("Andy")
                    .coordinatorWhatsapp("+5491100000001")
                    .postBookingMessage("Te contactamos en 24hs")
                    .build();

            // La bifurcación del frontend se basa en manualPendingConfirm
            // No: status (porque PENDING_APPROVAL también es PENDING sin el flag)
            assertThat(confirmedDto.getManualPendingConfirm())
                    .as("Turno CONFIRMED no debe tener manualPendingConfirm=true")
                    .isFalse();
            assertThat(pendingDto.getManualPendingConfirm())
                    .as("Turno pendiente por confirmación manual debe tener manualPendingConfirm=true")
                    .isTrue();

            // El campo discriminante para la pantalla del cliente es manualPendingConfirm, no el status
            // (PENDING_APPROVAL tiene status=PENDING_APPROVAL pero manualPendingConfirm=false)
            assertThat(pendingDto.getStatus()).isEqualTo(AppointmentStatus.PENDING);
            assertThat(confirmedDto.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        }
    }

    // ════════════════════════════════════════════════════════════════════════════
    // helpers
    // ════════════════════════════════════════════════════════════════════════════

    /**
     * Construye un Appointment mínimo para usar como return value de appointmentRepository.save().
     * Simula el objeto persistido con ID asignado y estado final.
     */
    private Appointment buildMinimalSavedAppointment(Long id, AppointmentStatus status, boolean manualPendingConfirm) {
        return Appointment.builder()
                .id(id)
                .date(FUTURE_DATE)
                .startTime(FUTURE_TIME)
                .endTime(FUTURE_TIME.plusMinutes(50))
                .status(status)
                .manualPendingConfirm(manualPendingConfirm)
                .company(companyWithManual)
                .service(svc)
                .professional(professional)
                .maxCapacity(1)
                .currentParticipants(0)
                .isActive(true)
                .build();
    }
}
