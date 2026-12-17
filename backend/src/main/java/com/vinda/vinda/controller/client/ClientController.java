package com.vinda.vinda.controller.client;

import com.vinda.vinda.model.dto.appointment.AppointmentCancelDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentCreateDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentRescheduleDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.appointment.BookSlotRequestDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingCreateRequestDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingPreviewDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingResponseDTO;
import com.vinda.vinda.service.RecurringBookingService;
import com.vinda.vinda.model.dto.client.CalendarColorSettingsDTO;
import com.vinda.vinda.model.dto.client.ClientAgendaEventDTO;
import com.vinda.vinda.model.dto.client.ClientAgendaResponseDTO;
import com.vinda.vinda.model.dto.client.ClientResponseDTO;
import com.vinda.vinda.model.dto.client.ClientUpdateDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalResponseDTO;
import com.vinda.vinda.model.dto.user.ConvertToProfessionalDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.PersonalEventService;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.UserAccountService;
// ❌ ELIMINADO: AppointmentParticipantService (deprecado)
import com.vinda.vinda.service.adapter.ProfileAdapter;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import com.vinda.vinda.model.dto.common.PageResponseDTO;

import com.vinda.vinda.model.dto.strike.ClientMyStrikeDTO;
import com.vinda.vinda.model.dto.walkin.WalkInClientResponseDTO;
import com.vinda.vinda.model.dto.walkin.WalkInLinkRequestDTO;
import com.vinda.vinda.service.WalkInClientService;
import com.vinda.vinda.service.WhatsAppMessageService;
import org.springframework.transaction.annotation.Transactional;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.util.PhoneUtils;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.security.SecureRandom;

/**
 * Controlador para operaciones del cliente.
 * Usa JWT para obtener el cliente autenticado.
 */
@Slf4j
@RestController
@RequestMapping("/api/client")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class ClientController {

    private final ClientProfileService clientProfileService;
    private final AppointmentService appointmentService;
    private final PersonalEventService personalEventService;
    private final SecurityUtils securityUtils;
    private final com.vinda.vinda.service.ClientProfileResolver clientProfileResolver;
    private final UserAccountService userAccountService;
    private final ProfessionalProfileService professionalProfileService;
    private final FamilyMemberService familyMemberService;
    private final StrikeService strikeService;
    private final WalkInClientService walkInClientService;
    private final com.vinda.vinda.service.DynamicSlotsService dynamicSlotsService;
    private final com.vinda.vinda.repository.ServiceRepository serviceRepository;
    private final com.vinda.vinda.repository.BranchRepository branchRepository;
    private final com.vinda.vinda.repository.RoomRepository roomRepository;
    private final com.vinda.vinda.service.RatingService ratingService;
    private final WhatsAppMessageService whatsAppMessageService;
    private final UserAccountRepository userAccountRepository;
    private final RecurringBookingService recurringBookingService;

    /**
     * Obtiene el ClientProfile del usuario autenticado (cliente).
     * Si el usuario es profesional y no tiene ClientProfile, lo crea automáticamente.
     * Aplica Strategy Pattern a través de PatientProfileResolver.
     * 
     * @return ClientProfile del usuario autenticado (cliente)
     */
    private ClientProfile getCurrentClient() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                    "No authenticated user found");
        }
        
        com.vinda.vinda.model.entity.UserAccount userAccount = userAccountService.findById(userId);
        return clientProfileResolver.resolveClientProfile(userAccount);
    }

    @GetMapping("/me")
    public ResponseEntity<ClientResponseDTO> getMyProfile() {
        ClientProfile client = getCurrentClient();
        ClientResponseDTO response = clientProfileService.getProfile(client.getId());
        return ResponseEntity.ok(response);
    }

    @PutMapping("/me")
    public ResponseEntity<ClientResponseDTO> updateMyProfile(
            @Valid @RequestBody ClientUpdateDTO updateDTO) {
        ClientProfile client = getCurrentClient();
        ClientResponseDTO response = clientProfileService.updateProfile(
                client.getId(), updateDTO);
        return ResponseEntity.ok(response);
    }

    /** PO §26 — colores del calendario del cliente (persistente). */
    @GetMapping("/calendar-color-settings")
    public ResponseEntity<CalendarColorSettingsDTO> getCalendarColorSettings() {
        ClientProfile client = getCurrentClient();
        return ResponseEntity.ok(clientProfileService.getCalendarColorSettings(client.getId()));
    }

    @PutMapping("/calendar-color-settings")
    public ResponseEntity<CalendarColorSettingsDTO> updateCalendarColorSettings(
            @Valid @RequestBody CalendarColorSettingsDTO dto) {
        ClientProfile client = getCurrentClient();
        return ResponseEntity.ok(clientProfileService.updateCalendarColorSettings(client.getId(), dto));
    }

    /**
     * Lista las penalizaciones (strikes) del cliente autenticado por empresa.
     * Fase 4B: el cliente ve en qué empresas tiene penalizaciones y cuándo se resetean.
     */
    @GetMapping("/strikes")
    public ResponseEntity<List<ClientMyStrikeDTO>> getMyStrikes() {
        ClientProfile client = getCurrentClient();
        List<ClientMyStrikeDTO> strikes = strikeService.getMyStrikes(client);
        return ResponseEntity.ok(strikes);
    }

    @GetMapping("/appointments")
    public ResponseEntity<PageResponseDTO<AppointmentResponseDTO>> getMyAppointments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ClientProfile client = getCurrentClient();

        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        if (from == null) from = TimezoneUtils.nowDateTimeFallback().minusMonths(1);
        if (to   == null) to   = TimezoneUtils.nowDateTimeFallback().plusMonths(6);
        if (page < 0)   page = 0;
        if (size < 1)   size = 20;
        if (size > 100) size = 100;

        // ── 1. Turnos propios ────────────────────────────────────────────────
        // FIX PENTEST-OFF-04 (Agent C2 2026-05-22): el ClientController NUNCA debe exponer
        // prefilledWhatsAppUrl (URL prefab que codifica el teléfono del cliente, solo owner/supervisor).
        // Aplico stripPrivilegedFieldsForClient() en TODOS los responses de este controller.
        List<AppointmentResponseDTO> own =
                appointmentService.getAppointmentsByPatient(client, from, to).stream()
                        .map(AppointmentResponseDTO::stripPrivilegedFieldsForClient)
                        .collect(java.util.stream.Collectors.toList());

        // ── 2. Turnos reservados PARA MÍ por un tutor (cuenta fantasma) ─────
        UserAccount currentUser = userAccountService.findById(securityUtils.getCurrentUserId());
        List<AppointmentResponseDTO> bookedForMe =
                appointmentService.getAppointmentsForLinkedUser(
                        currentUser, from.toLocalDate(), to.toLocalDate()).stream()
                        .map(AppointmentResponseDTO::stripPrivilegedFieldsForClient)
                        .collect(java.util.stream.Collectors.toList());

        // ── 3. Merge sin duplicados, ordenar por fecha y hora ────────────────
        java.util.Set<Long> seen = new java.util.HashSet<>();
        List<AppointmentResponseDTO> combined = new java.util.ArrayList<>();
        own.stream()
           .filter(a -> a.getId() != null && seen.add(a.getId()))
           .forEach(combined::add);
        bookedForMe.stream()
           .filter(a -> a.getId() != null && seen.add(a.getId()))
           .forEach(combined::add);
        combined.sort(java.util.Comparator
                .comparing(AppointmentResponseDTO::getDate,
                        java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                .thenComparing(AppointmentResponseDTO::getStartTime,
                        java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));

        // ── 4. Paginación manual ─────────────────────────────────────────────
        int startIdx  = page * size;
        int endIdx    = Math.min(startIdx + size, combined.size());
        List<AppointmentResponseDTO> pageContent = startIdx < combined.size()
                ? combined.subList(startIdx, endIdx)
                : List.of();
        int totalPages = size > 0 ? (int) Math.ceil((double) combined.size() / size) : 0;
        boolean isFirst = page == 0;
        boolean isLast  = totalPages == 0 || page >= totalPages - 1;

        PageResponseDTO<AppointmentResponseDTO> response = PageResponseDTO.<AppointmentResponseDTO>builder()
                .content(pageContent)
                .page(page)
                .size(size)
                .totalElements((long) combined.size())
                .totalPages(totalPages)
                .first(isFirst)
                .last(isLast)
                .hasNext(!isLast)
                .hasPrevious(!isFirst)
                .build();

        return ResponseEntity.ok(response);
    }

    /**
     * Solicita un turno con un profesional.
     * Funciona tanto para clientes como para profesionales (que actúan como clientes).
     * 
     * Aplica Single Responsibility Principle - el controlador delega la resolución
     * de ClientProfile al servicio ClientProfileResolver.
     * 
     * @param professionalId ID del profesional con quien se solicita el turno
     * @param createDTO Datos del turno a crear
     * @return Turno creado
     */
    @PostMapping("/appointments")
    public ResponseEntity<AppointmentResponseDTO> requestAppointment(
            @RequestParam Long professionalId,
            @Valid @RequestBody AppointmentCreateDTO createDTO) {
        log.info("Requesting appointment with professional id: {}", professionalId);
        
        // Obtener ClientProfile del usuario autenticado (cliente) (crea uno si es profesional)
        ClientProfile client = getCurrentClient();
        
        // Obtener el profesional usando servicio
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        
        // Verificar que no sea el mismo profesional solicitando turno consigo mismo
        if (client.getUserAccount().getId().equals(professional.getUserAccount().getId())) {
            throw new IllegalStateException(
                    "Un profesional no puede solicitar un turno consigo mismo");
        }
        
        // No verificar vinculación - permitir que cualquier usuario solicite turno con cualquier profesional
        
        // V1.0: Service es opcional para compatibilidad (puede ser null)
        AppointmentResponseDTO appointment = appointmentService.createAppointment(
                professional,
                client,
                null, // service (opcional)
                createDTO.getStartAt(),
                createDTO.getEndAt(),
                AppointmentStatus.PENDING,
                createDTO.getModality(),
                com.vinda.vinda.model.enums.AppointmentActor.CLIENT
        );
        
        log.info("Appointment created successfully. Appointment id: {}, Client id: {}, Professional id: {}",
                appointment.getId(), client.getId(), professionalId);

        // FIX PENTEST-OFF-04: ver explicación en getMyAppointments arriba.
        return ResponseEntity.status(HttpStatus.CREATED).body(appointment.stripPrivilegedFieldsForClient());
    }

    /**
     * Reserva un appointment AVAILABLE (turno disponible).
     * El cliente se une a un turno ya generado por el owner/profesional.
     * 
     * Arquitectura V1.0: Soporta turnos grupales (múltiples clientes en un slot).
     * 
     * @param appointmentId ID del appointment a reservar
     * @return Appointment actualizado con el cliente agregado
     */
    @PostMapping("/appointments/{appointmentId}/book")
    public ResponseEntity<AppointmentResponseDTO> bookAppointment(@PathVariable Long appointmentId) {
        log.info("Client booking appointment id: {}", appointmentId);
        
        // Obtener ClientProfile del usuario autenticado
        ClientProfile client = getCurrentClient();
        
        // Verificar que el appointment existe y está disponible
        Appointment appointment = appointmentService.findById(appointmentId);
        
        if (appointment.getStatus() != AppointmentStatus.AVAILABLE) {
            throw new IllegalStateException(
                "El turno no está disponible para reservar. Status actual: " + appointment.getStatus());
        }
        
        // Usar el método joinAppointment que maneja capacidad y validaciones
        AppointmentResponseDTO response = appointmentService.joinAppointment(appointmentId, client);

        log.info("Appointment {} booked successfully by client {}", appointmentId, client.getId());

        // FIX PENTEST-OFF-04: ver explicación en getMyAppointments arriba.
        return ResponseEntity.ok(response.stripPrivilegedFieldsForClient());
    }

    /**
     * Busca y reserva un appointment AVAILABLE por criterios (fecha, hora, servicio, sucursal).
     * Este endpoint facilita la reserva desde el flujo público sin necesidad de tener el appointmentId.
     * La operación es atómica para evitar race conditions.
     * 
     * @param bookingRequest Datos del turno a buscar y reservar
     * @return Turno reservado
     */
    @PostMapping("/appointments/book-by-slot")
    public ResponseEntity<AppointmentResponseDTO> bookAppointmentBySlot(
            @Valid @RequestBody BookSlotRequestDTO bookingRequest) {
        log.info("Client booking appointment by slot: date={}, time={}, service={}, branch={}",
                bookingRequest.getDate(), bookingRequest.getTime(),
                bookingRequest.getServiceId(), bookingRequest.getBranchId());

        ClientProfile client = getCurrentClient();

        // ── Detectar si el profesional tiene dynamic slots ────────────────────
        // E-001/E-005 fix (2026-04-20): cuando professionalId == null, intentamos
        // auto-seleccionar el ÚNICO profesional dinámico de la sucursal para ese servicio.
        // SI hay exactamente 1 → setear professionalId y continuar flujo dinámico.
        // SI hay 0 o 2+ → caer a flujo clásico (pre-generado). Scope V1: 1×1.
        boolean useDynamic = false;
        int bufferMinutes = 0;
        if (bookingRequest.getServiceId() != null && bookingRequest.getBranchId() != null) {
            if (bookingRequest.getProfessionalId() == null) {
                // Auto-resolve: buscar único profesional dinámico en la sucursal para este servicio
                java.util.Optional<com.vinda.vinda.model.entity.ProfessionalCompanyAssignment> resolved =
                        dynamicSlotsService.resolveUniqueDynamicProfessional(
                                bookingRequest.getBranchId(), bookingRequest.getServiceId());
                if (resolved.isPresent()) {
                    Long resolvedId = resolved.get().getProfessional().getId();
                    // Mutamos el request DTO para que el resto del flujo use el profesional resuelto
                    bookingRequest.setProfessionalId(resolvedId);
                    log.info("[E-001-FIX] Auto-assigned único profesional dinámico id={} para branchId={} serviceId={}",
                            resolvedId, bookingRequest.getBranchId(), bookingRequest.getServiceId());
                }
                // Si resolved.isEmpty() → professionalId sigue null → flujo clásico abajo
            }

            if (bookingRequest.getProfessionalId() != null) {
                com.vinda.vinda.model.entity.Service service = serviceRepository.findById(bookingRequest.getServiceId()).orElse(null);
                if (service != null && service.getCompany() != null) {
                    useDynamic = dynamicSlotsService.isDynamicSlotsEnabled(
                            bookingRequest.getProfessionalId(), service.getCompany().getId());
                    if (useDynamic) {
                        bufferMinutes = dynamicSlotsService.getBufferMinutes(
                                bookingRequest.getProfessionalId(), service.getCompany().getId());
                    }
                }
            }
        }

        if (useDynamic) {
            return bookDynamicSlot(bookingRequest, client, bufferMinutes);
        }

        // ── Flujo clásico: buscar appointment pre-generado ────────────────────
        Appointment appointment = appointmentService.findAvailableAppointmentBySlot(
                bookingRequest.getServiceId(),
                bookingRequest.getBranchId(),
                bookingRequest.getProfessionalId(),
                bookingRequest.getDate(),
                bookingRequest.getTime()
        );

        if (appointment == null) {
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                "No se encontró un turno disponible para los criterios especificados. " +
                "El turno puede haberse ocupado recientemente o no cumple con los requisitos de disponibilidad.");
        }

        // ── Gestión familiar ───────────────────────────────────────────────
        UserAccount bookedByUser = null;
        FamilyMember bookedForFamilyMember = null;
        if (bookingRequest.getBookedForFamilyMemberId() != null) {
            Long userId = securityUtils.getCurrentUserId();
            bookedByUser = userAccountService.findById(userId);
            bookedForFamilyMember = familyMemberService.findById(
                    bookingRequest.getBookedForFamilyMemberId());
            if (!familyMemberService.isDependent(bookedByUser, bookedForFamilyMember)) {
                return ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN).build();
            }
        }

        com.vinda.vinda.model.enums.PaymentMethod paymentMethod = null;
        if (bookingRequest.getPaymentMethod() != null && !bookingRequest.getPaymentMethod().isBlank()) {
            try {
                paymentMethod = com.vinda.vinda.model.enums.PaymentMethod.valueOf(bookingRequest.getPaymentMethod());
            } catch (IllegalArgumentException ignored) { }
        }

        try {
            AppointmentResponseDTO response;
            if (bookedForFamilyMember != null) {
                response = appointmentService.joinAppointment(
                        appointment.getId(), client, bookedByUser, bookedForFamilyMember);
            } else if (paymentMethod != null && paymentMethod != com.vinda.vinda.model.enums.PaymentMethod.STANDARD) {
                response = appointmentService.joinAppointment(
                        appointment.getId(), client, paymentMethod);
            } else {
                response = appointmentService.joinAppointment(appointment.getId(), client);
            }

            log.info("Appointment {} booked by client {} (paymentMethod={}, familyMember={})",
                    appointment.getId(), client.getId(),
                    paymentMethod, bookingRequest.getBookedForFamilyMemberId());

            // FIX PENTEST-OFF-04: ver explicación en getMyAppointments arriba.
            return ResponseEntity.ok(response.stripPrivilegedFieldsForClient());
        } catch (IllegalStateException e) {
            log.warn("[WARN] [APPOINTMENT] Slot occupied during booking: {}", e.getMessage());
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                "El turno seleccionado ya no está disponible. Por favor, seleccioná otro horario.");
        }
    }

    /**
     * Ruta de booking dinámico: crea el appointment al vuelo con lock pesimista.
     */
    private ResponseEntity<AppointmentResponseDTO> bookDynamicSlot(
            BookSlotRequestDTO request, ClientProfile client, int bufferMinutes) {
        log.info("[DYNAMIC-BOOKING] Creating dynamic appointment for client {}", client.getId());

        com.vinda.vinda.model.entity.Service service = serviceRepository.findById(request.getServiceId())
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Service", request.getServiceId()));

        com.vinda.vinda.model.entity.Branch branch = branchRepository.findById(request.getBranchId())
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Branch", request.getBranchId()));

        ProfessionalProfile professional = professionalProfileService.findById(request.getProfessionalId());

        // Buscar una sala disponible del profesional en la sucursal
        com.vinda.vinda.model.entity.Room room = roomRepository.findByBranch(branch).stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsActive()))
                .findFirst()
                .orElse(null);

        try {
            AppointmentResponseDTO response = appointmentService.createDynamicAppointment(
                    professional, client, service, branch, room,
                    request.getDate(), request.getTime(),
                    bufferMinutes, com.vinda.vinda.model.enums.AppointmentActor.CLIENT);

            log.info("[DYNAMIC-BOOKING] Dynamic appointment created for client {}", client.getId());
            // FIX PENTEST-OFF-04: ver explicación en getMyAppointments arriba.
            return ResponseEntity.ok(response.stripPrivilegedFieldsForClient());
        } catch (com.vinda.vinda.exception.AppointmentOverlapException e) {
            log.warn("[DYNAMIC-BOOKING] Overlap detected: {}", e.getMessage());
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                "Este horario ya fue reservado por otro cliente. Por favor, seleccioná otro horario.");
        }
    }

    /**
     * Obtiene el detalle completo de un turno por ID para el cliente autenticado.
     * Retorna clientNames, maxCapacity, currentParticipants y companyId.
     * El cliente debe ser participante del turno (via appointment_clients).
     *
     * GET /api/client/appointments/{id}
     */
    @GetMapping("/appointments/{id}")
    public ResponseEntity<AppointmentResponseDTO> getAppointmentById(@PathVariable Long id) {
        ClientProfile client = getCurrentClient();
        // FIX PENTEST-OFF-04: service ya null-out prefilledWhatsAppUrl en branch CLIENT
        // (AppointmentServiceImpl.getAppointmentById). Aplicamos también acá como defense in depth.
        AppointmentResponseDTO appointment = appointmentService.getAppointmentById(id, null, client);
        return ResponseEntity.ok(appointment != null ? appointment.stripPrivilegedFieldsForClient() : null);
    }

    /**
     * Descarga turno en formato iCalendar (.ics) para importar en Google Calendar, Outlook, etc.
     * Solo si el cliente es participante del turno.
     *
     * GET /api/client/appointments/{id}/ical
     */
    @GetMapping(value = "/appointments/{id}/ical", produces = "text/calendar;charset=UTF-8")
    public ResponseEntity<String> downloadAppointmentIcs(@PathVariable Long id) {
        ClientProfile client = getCurrentClient();
        String ics = appointmentService.buildClientAppointmentIcs(id, client);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"vinda-turno-" + id + ".ics\"")
                .body(ics);
    }

    @PatchMapping("/appointments/{id}/cancel")
    public ResponseEntity<AppointmentResponseDTO> cancelAppointment(
            @PathVariable Long id,
            @RequestBody(required = false) AppointmentCancelDTO cancelDTO) {
        ClientProfile client = getCurrentClient();
        
        // ✅ V12+: Verificar que el turno pertenezca al cliente usando FK directo
        Appointment appointment = appointmentService.findById(id);
        if (appointment.getClient() == null || 
            !appointment.getClient().getId().equals(client.getId())) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", id);
        }
        
        String reason = cancelDTO != null ? cancelDTO.getCancellationReason() : null;
        AppointmentResponseDTO response = appointmentService.cancelAppointment(id, reason, com.vinda.vinda.model.enums.AppointmentActor.CLIENT);
        // FIX PENTEST-OFF-04: ver explicación en getMyAppointments arriba.
        return ResponseEntity.ok(response.stripPrivilegedFieldsForClient());
    }

    /**
     * Reprograma un turno del cliente. Solo cuando lo hace el propio cliente se incrementa changesCount.
     * PATCH /api/client/appointments/{id}/reschedule
     */
    @PatchMapping("/appointments/{id}/reschedule")
    public ResponseEntity<AppointmentResponseDTO> rescheduleAppointment(
            @PathVariable Long id,
            @Valid @RequestBody AppointmentRescheduleDTO dto) {
        ClientProfile client = getCurrentClient();
        Appointment appointment = appointmentService.findById(id);
        if (appointment.getClient() == null || !appointment.getClient().getId().equals(client.getId())) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", id);
        }
        AppointmentResponseDTO response = appointmentService.rescheduleAppointment(
                id, dto.getStartAt(), dto.getEndAt(), dto.getModality(), com.vinda.vinda.model.enums.AppointmentActor.CLIENT);
        // FIX PENTEST-OFF-04: ver explicación en getMyAppointments arriba.
        return ResponseEntity.ok(response.stripPrivilegedFieldsForClient());
    }

    /**
     * Confirma asistencia al turno desde la push notification.
     * El cliente indica que asistirá — informativo para el profesional/owner.
     * NO cancela ni modifica el status del turno.
     *
     * PATCH /api/client/appointments/{id}/confirm-attendance
     */
    @PatchMapping("/appointments/{id}/confirm-attendance")
    public ResponseEntity<AppointmentResponseDTO> confirmAttendance(@PathVariable Long id) {
        ClientProfile client = getCurrentClient();
        Appointment appointment = appointmentService.findById(id);

        if (appointment.getClient() == null || !appointment.getClient().getId().equals(client.getId())) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", id);
        }
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new IllegalStateException("Solo se puede confirmar asistencia en turnos con status CONFIRMED");
        }

        appointment.setClientAttendanceConfirmed(true);
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        appointment.setClientAttendanceConfirmedAt(TimezoneUtils.nowDateTimeFallback());
        AppointmentResponseDTO response = appointmentService.saveAndMap(appointment);
        log.info("Client {} confirmed attendance for appointment {}", client.getId(), id);
        // FIX PENTEST-OFF-04: ver explicación en getMyAppointments arriba.
        return ResponseEntity.ok(response.stripPrivilegedFieldsForClient());
    }

    /**
     * Convierte un cliente en profesional.
     * Crea un ProfessionalProfile y actualiza el rol del UserAccount.
     *
     * Aplica Single Responsibility Principle - el controlador delega
     * la creación del perfil y actualización del rol a los servicios correspondientes.
     *
     * @param convertDTO Datos para crear el perfil profesional
     * @return ProfessionalResponseDTO con el perfil creado
     */
    @PostMapping("/convert-to-professional")
    public ResponseEntity<ProfessionalResponseDTO> convertToProfessional(
            @Valid @RequestBody ConvertToProfessionalDTO convertDTO) {
        log.info("Converting client to professional");
        
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                    "No authenticated user found");
        }
        
        UserAccount userAccount = userAccountService.findById(userId);

        // Refactor 2026-04-27: AccountRole.USER reemplaza com.vinda.vinda.model.enums.AppointmentActor.CLIENT como default. Los
        // ADMIN no pueden convertirse en profesionales (no es su flujo).
        if (userAccount.getRole() != com.vinda.vinda.model.enums.AccountRole.USER) {
            throw new IllegalStateException(
                    "Solo los usuarios USER pueden convertirse en profesionales");
        }
        
        // Verificar que no tenga ya un ProfessionalProfile usando servicio
        try {
            professionalProfileService.findByUserAccount(userAccount);
            throw new IllegalStateException(
                    "El usuario ya tiene un perfil profesional");
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            // No tiene perfil profesional, continuar
        }
        
        // Obtener datos del ClientProfile para usar como base
        ClientProfile clientProfile = clientProfileService.findByUserAccount(userAccount);
        
        // Crear ProfessionalProfile
        ProfessionalProfile professionalProfile = professionalProfileService.create(
                userAccount,
                convertDTO.getFullName() != null ? convertDTO.getFullName() : clientProfile.getFullName(),
                convertDTO.getPhone() != null ? convertDTO.getPhone() : clientProfile.getPhone(),
                convertDTO.getBio(),
                convertDTO.getDefaultSlotMinutes(),
                convertDTO.getTimezone()
        );
        
        // Refactor 2026-04-27: el AccountRole queda como USER. El rol PROFESSIONAL
        // intra-empresa se asigna después via UserRoleAssignment cuando el OWNER
        // de la clínica lo invita. Acá solo creamos el ProfessionalProfile.


        log.info("Client converted to professional successfully. User id: {}, Professional id: {}", 
                userId, professionalProfile.getId());
        
        ProfessionalResponseDTO response = professionalProfileService.getProfile(professionalProfile.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Obtiene la agenda completa del cliente (turnos confirmados + eventos personales).
     * Usado para detectar conflictos al reservar nuevos turnos.
     * 
     * GET /api/client/agenda?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD
     */
    @GetMapping("/agenda")
    public ResponseEntity<ClientAgendaResponseDTO> getClientAgenda(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        log.info("[INFO][CLIENT-AGENDA] Getting agenda for range: {} to {}", startDate, endDate);

        ClientProfile client = getCurrentClient();

        // ── 1. Turnos propios (CONFIRMED) ────────────────────────────────────
        List<Appointment> ownAppointments = appointmentService.getClientAppointmentsByDateRange(
                client, startDate, endDate, AppointmentStatus.CONFIRMED);

        // ── 2. Turnos reservados PARA MÍ por un tutor (cuenta fantasma) ─────
        UserAccount currentUser = userAccountService.findById(securityUtils.getCurrentUserId());
        List<com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO> bookedForMe =
                appointmentService.getAppointmentsForLinkedUser(currentUser, startDate, endDate);

        // ── 3. Merge sin duplicados ───────────────────────────────────────────
        java.util.Set<Long> seen = new java.util.HashSet<>();
        List<ClientAgendaEventDTO> events = new java.util.ArrayList<>();

        ownAppointments.forEach(apt -> {
            if (apt.getId() != null && seen.add(apt.getId())) {
                events.add(ClientAgendaEventDTO.builder()
                        .id(apt.getId())
                        .title(apt.getService() != null ? apt.getService().getName() : "Turno")
                        .date(apt.getDate())
                        .startTime(apt.getStartTime())
                        .endTime(apt.getEndTime())
                        .type("APPOINTMENT")
                        .companyName(apt.getCompany() != null ? apt.getCompany().getName() : null)
                        .fixedClassEnrollmentId(apt.getFixedClassEnrollmentId())
                        .creditTransactionId(apt.getCreditTransactionId())
                        .build());
            }
        });

        bookedForMe.forEach(apt -> {
            if (apt.getId() != null && seen.add(apt.getId())) {
                String title = apt.getServiceName() != null ? apt.getServiceName() : "Turno";
                if (apt.getBookedByUserName() != null) {
                    title += " (por " + apt.getBookedByUserName() + ")";
                }
                events.add(ClientAgendaEventDTO.builder()
                        .id(apt.getId())
                        .title(title)
                        .date(apt.getDate())
                        .startTime(apt.getStartTime())
                        .endTime(apt.getEndTime())
                        .type("APPOINTMENT")
                        .companyName(apt.getCompanyName())
                        .fixedClassEnrollmentId(apt.getFixedClassEnrollmentId())
                        .creditTransactionId(apt.getCreditTransactionId())
                        .build());
            }
        });

        // ── 4. Eventos personales (expandidos por recurrencia en el rango) ───
        Long agendaUserId = securityUtils.getCurrentUserId();
        if (agendaUserId != null) {
            events.addAll(personalEventService.buildAgendaEvents(agendaUserId, startDate, endDate));
        }

        log.info("[INFO][CLIENT-AGENDA] Found {} events ({} own + {} booked-for-me + personal)",
                events.size(), ownAppointments.size(), bookedForMe.size());

        return ResponseEntity.ok(ClientAgendaResponseDTO.builder()
                .events(events)
                .build());
    }

    @GetMapping("/walk-in-matches")
    public ResponseEntity<List<WalkInClientResponseDTO>> findWalkInMatches() {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        ClientProfile profile = clientProfileResolver.resolveClientProfile(user);
        List<WalkInClientResponseDTO> matches = walkInClientService.findMatchesForRegistration(
                user.getEmail(), profile.getPhone());
        return ResponseEntity.ok(matches);
    }

    @PostMapping("/walk-in-link")
    public ResponseEntity<Void> linkWalkIns(@Valid @RequestBody WalkInLinkRequestDTO dto) {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        ClientProfile profile = clientProfileResolver.resolveClientProfile(user);
        walkInClientService.linkWalkIns(dto, profile.getId());
        return ResponseEntity.ok().build();
    }

    // ── Phone Verification (WA-to-Account Linking) ──────────────────────────

    /**
     * POST /api/client/verify-phone/send
     *
     * Sends a 6-digit verification code to the user's phone via WhatsApp.
     * The phone number is taken from the user's profile (UserAccount.phone).
     * Code is valid for 10 minutes.
     */
    @PostMapping("/verify-phone/send")
    @Transactional
    public ResponseEntity<Map<String, String>> sendPhoneVerificationCode() {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);

        if (user.getPhone() == null || user.getPhone().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "No tenés un teléfono configurado en tu perfil. Agregalo primero."));
        }

        if (Boolean.TRUE.equals(user.getPhoneVerified())) {
            return ResponseEntity.ok(Map.of("message", "Tu teléfono ya está verificado."));
        }

        String normalized = PhoneUtils.toWhatsAppNumber(user.getPhone());
        if (normalized == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "El número de teléfono no tiene un formato válido."));
        }

        // Rate limit: don't allow re-send if code was sent less than 60 seconds ago
        if (user.getPhoneVerificationExpiry() != null
                // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
                && user.getPhoneVerificationExpiry().minusMinutes(9).isAfter(TimezoneUtils.nowDateTimeFallback())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Ya se envió un código. Esperá un minuto antes de solicitar otro."));
        }

        // Generate 6-digit code
        SecureRandom random = new SecureRandom();
        String code = String.format("%06d", random.nextInt(1_000_000));

        user.setPhoneVerificationCode(code);
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        user.setPhoneVerificationExpiry(TimezoneUtils.nowDateTimeFallback().plusMinutes(10));
        userAccountRepository.save(user);

        // Send via WhatsApp
        whatsAppMessageService.sendTextMessage(normalized,
                "Tu código de verificación VINDA es: " + code + ". Válido por 10 minutos.");

        log.info("[PhoneVerify] Code sent to user={}", userId);
        return ResponseEntity.ok(Map.of("message", "Código enviado a tu WhatsApp."));
    }

    /**
     * POST /api/client/verify-phone/confirm
     *
     * Validates the 6-digit code and marks the phone as verified.
     * Only verified phones can be automatically linked to WA bookings.
     */
    @PostMapping("/verify-phone/confirm")
    @Transactional
    public ResponseEntity<Map<String, String>> confirmPhoneVerificationCode(
            @RequestBody Map<String, String> body) {
        String code = body.get("code");
        if (code == null || code.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "El código es obligatorio."));
        }

        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);

        if (Boolean.TRUE.equals(user.getPhoneVerified())) {
            return ResponseEntity.ok(Map.of("message", "Tu teléfono ya está verificado."));
        }

        if (user.getPhoneVerificationCode() == null || user.getPhoneVerificationExpiry() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "No hay un código pendiente. Solicitá uno nuevo."));
        }

        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        if (TimezoneUtils.nowDateTimeFallback().isAfter(user.getPhoneVerificationExpiry())) {
            // Clear expired code
            user.setPhoneVerificationCode(null);
            user.setPhoneVerificationExpiry(null);
            userAccountRepository.save(user);
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "El código expiró. Solicitá uno nuevo."));
        }

        if (!code.trim().equals(user.getPhoneVerificationCode())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Código incorrecto. Intentá de nuevo."));
        }

        // Mark phone as verified, clear code
        user.setPhoneVerified(true);
        user.setPhoneVerificationCode(null);
        user.setPhoneVerificationExpiry(null);
        userAccountRepository.save(user);

        log.info("[PhoneVerify] Phone verified for user={}", userId);
        return ResponseEntity.ok(Map.of("message", "Teléfono verificado correctamente."));
    }

    /**
     * GET /api/client/feedback/prompt-eligible
     *
     * Determina si se debe mostrar el modal de feedback al cliente autenticado.
     * Condiciones: turno COMPLETED en las últimas 24h sin calificar,
     * y no haber calificado en los últimos 7 días (frequency suppression).
     *
     * @return {"eligible": true/false}
     */
    @GetMapping("/feedback/prompt-eligible")
    public ResponseEntity<java.util.Map<String, Boolean>> isFeedbackPromptEligible() {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        ClientProfile profile = clientProfileResolver.resolveClientProfile(user);
        boolean eligible = ratingService.isFeedbackPromptEligible(profile, userId);
        return ResponseEntity.ok(java.util.Map.of("eligible", eligible));
    }

    // ==================== RECURRING BOOKING (V1.0 — GAP #9) ====================

    /**
     * Preview de fechas para una serie recurrente. El frontend lo invoca antes del
     * create para que el cliente vea las N fechas y advertencias de disponibilidad.
     *
     * <p>POST /api/client/appointments/recurring/preview</p>
     */
    @PostMapping("/appointments/recurring/preview")
    public ResponseEntity<RecurringBookingPreviewDTO> previewRecurringBooking(
            @Valid @RequestBody RecurringBookingCreateRequestDTO request) {
        ClientProfile client = getCurrentClient();
        RecurringBookingPreviewDTO preview = recurringBookingService.preview(request, client);
        return ResponseEntity.ok(preview);
    }

    /**
     * Crea la serie completa (N appointments con FK a la misma RecurringBooking).
     * Atómico: si una ocurrencia falla, rollback total.
     *
     * <p>POST /api/client/appointments/book-recurring</p>
     */
    @PostMapping("/appointments/book-recurring")
    public ResponseEntity<RecurringBookingResponseDTO> bookRecurringSeries(
            @Valid @RequestBody RecurringBookingCreateRequestDTO request) {
        ClientProfile client = getCurrentClient();
        log.info("Client {} requesting recurring booking series ({} occurrences, frequency={})",
                client.getId(), request.getOccurrences(), request.getFrequency());
        RecurringBookingResponseDTO response = recurringBookingService.create(request, client);
        log.info("Recurring booking series {} created with {} appointments",
                response.getId(), response.getAppointmentIds().size());
        return ResponseEntity.ok(response);
    }

    /**
     * Cancela la serie completa (todos los appointments futuros pasan a CANCELLED).
     * Los pasados / cerrados permanecen intactos.
     *
     * <p>DELETE /api/client/appointments/recurring/{id}</p>
     */
    @DeleteMapping("/appointments/recurring/{id}")
    public ResponseEntity<Void> cancelRecurringSeries(
            @PathVariable Long id,
            @RequestParam(required = false) String reason) {
        ClientProfile client = getCurrentClient();
        recurringBookingService.cancelSeries(id, client, reason);
        return ResponseEntity.noContent().build();
    }
}

