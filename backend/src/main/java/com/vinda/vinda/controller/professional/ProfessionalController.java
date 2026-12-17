package com.vinda.vinda.controller.professional;

import com.vinda.vinda.model.dto.appointment.AppointmentCancelDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentCreateDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.appointment.MarkAppointmentPaymentRequestDTO;
import com.vinda.vinda.model.dto.professional.ClientLinkCreateDTO;
import com.vinda.vinda.model.dto.professional.ClientLinkNoteUpdateDTO;
import com.vinda.vinda.model.dto.professional.ClientListItemDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalResponseDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalUpdateDTO;
import com.vinda.vinda.model.dto.schedule.AvailableSlotsResponseDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleExceptionCreateDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleExceptionResponseDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleResponseDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleUpdateDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.StrikeService;
import java.util.Optional;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.ProfessionalClientLinkService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.ProfessionalScheduleService;
import com.vinda.vinda.service.ScheduleExceptionService;
import com.vinda.vinda.service.finder.ClientFinderService;
// ❌ ELIMINADO: AppointmentParticipantService (deprecado)
// ❌ ELIMINADO: RoomScheduleTemplateService (deprecado)
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import com.vinda.vinda.model.dto.common.PageResponseDTO;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Controlador para operaciones del profesional.
 * Usa JWT para obtener el profesional autenticado.
 */
@Slf4j
@RestController
@RequestMapping("/api/professional")
@RequiredArgsConstructor
@Tag(name = "Professional", description = "Endpoints para operaciones de profesionales")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize(SecurityRoles.IS_PROFESSIONAL_OR_OWNER)
public class ProfessionalController {

    private final ProfessionalProfileService professionalProfileService;
    private final ProfessionalClientLinkService clientLinkService;
    private final ProfessionalScheduleService scheduleService;
    private final AppointmentService appointmentService;
    private final StrikeService strikeService;
    private final ClientProfileService clientProfileService;
    private final ClientFinderService clientFinderService;
    private final ScheduleExceptionService scheduleExceptionService;
    private final AvailabilityService availabilityService;
    // ❌ ELIMINADO: appointmentParticipantService (deprecado)
    private final SecurityUtils securityUtils;
    // ❌ ELIMINADO: roomScheduleTemplateService (deprecado)
    private final com.vinda.vinda.service.ScheduleManagementService scheduleManagementService;
    private final com.vinda.vinda.repository.CompanyRepository companyRepository;
    private final com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository assignmentRepository; // ✅ NUEVO
    private final ProfessionalProfileRepository professionalProfileRepository; // ✅ NUEVO para getCurrentProfessional fix
    private final com.vinda.vinda.service.LoyaltyService loyaltyService;
    private final UserAccountRepository userAccountRepository;

    private ProfessionalProfile getCurrentProfessional() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            log.error("No authenticated user found");
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                    "No authenticated user found");
        }
        
        // ✅ FIX: Buscar ProfessionalProfile por userAccountId en lugar de profileId
        // El profileId del JWT apunta a ClientProfile, no a ProfessionalProfile
        Optional<ProfessionalProfile> professionalOpt = 
                professionalProfileRepository.findByUserAccountId(userId);
        
        if (!professionalOpt.isPresent()) {
            log.error("User {} does not have a ProfessionalProfile", userId);
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                    "User does not have a professional profile. Please complete professional setup first.");
        }
        
        return professionalOpt.get();
    }

    @Operation(
            summary = "Obtener perfil del profesional autenticado",
            description = "Retorna el perfil del profesional actualmente autenticado"
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Perfil obtenido exitosamente"),
            @ApiResponse(responseCode = "401", description = "No autenticado"),
            @ApiResponse(responseCode = "404", description = "Perfil no encontrado")
    })
    @GetMapping("/me")
    public ResponseEntity<ProfessionalResponseDTO> getMyProfile() {
        ProfessionalProfile professional = getCurrentProfessional();
        ProfessionalResponseDTO response = professionalProfileService.getProfile(professional.getId());
        return ResponseEntity.ok(response);
    }

    @PutMapping("/me")
    public ResponseEntity<ProfessionalResponseDTO> updateMyProfile(
            @Valid @RequestBody ProfessionalUpdateDTO updateDTO) {
        ProfessionalProfile professional = getCurrentProfessional();
        ProfessionalResponseDTO response = professionalProfileService.updateProfile(
                professional.getId(), updateDTO);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/clients")
    public ResponseEntity<PageResponseDTO<ClientListItemDTO>> getMyPatients(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String search) {
        ProfessionalProfile professional = getCurrentProfessional();

        // Validate pagination parameters
        if (page < 0) page = 0;
        if (size < 1) size = 20;
        if (size > 100) size = 100; // Max 100 items per page

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<ClientListItemDTO> patientsPage = clientLinkService.getClientsByProfessional(professional, pageable, search);
        
        PageResponseDTO<ClientListItemDTO> response = PageResponseDTO.<ClientListItemDTO>builder()
                .content(patientsPage.getContent())
                .page(patientsPage.getNumber())
                .size(patientsPage.getSize())
                .totalElements(patientsPage.getTotalElements())
                .totalPages(patientsPage.getTotalPages())
                .first(patientsPage.isFirst())
                .last(patientsPage.isLast())
                .hasNext(patientsPage.hasNext())
                .hasPrevious(patientsPage.hasPrevious())
                .build();
        
        return ResponseEntity.ok(response);
    }

    @PostMapping("/clients/link")
    public ResponseEntity<String> linkPatient(
            @Valid @RequestBody ClientLinkCreateDTO linkDTO) {
        ProfessionalProfile professional = getCurrentProfessional();
        ClientProfile client = clientFinderService.findClientByEmail(linkDTO.getClientEmail());

        // T-09: If the client's UserAccount is missing fullName or phone, fill them
        // from the values the professional provided. Never overwrite existing data.
        UserAccount clientUser = client.getUserAccount();
        if (clientUser != null) {
            boolean needsSave = false;
            if (linkDTO.getFullName() != null && !linkDTO.getFullName().isBlank()
                    && (clientUser.getFullName() == null || clientUser.getFullName().isBlank())) {
                clientUser.setFullName(linkDTO.getFullName().trim());
                needsSave = true;
            }
            if (linkDTO.getPhone() != null && !linkDTO.getPhone().isBlank()
                    && (clientUser.getPhone() == null || clientUser.getPhone().isBlank())) {
                clientUser.setPhone(linkDTO.getPhone().trim());
                needsSave = true;
            }
            if (needsSave) {
                userAccountRepository.save(clientUser);
                log.debug("Updated UserAccount {} with professional-supplied name/phone during link", clientUser.getId());
            }
        }

        clientLinkService.createOrReactivate(professional, client, linkDTO.getInternalNotes());
        return ResponseEntity.status(HttpStatus.CREATED).body("Client linked successfully");
    }

    @PutMapping("/clients/{patientId}/note")
    public ResponseEntity<String> updatePatientNote(
            @PathVariable Long patientId,
            @Valid @RequestBody ClientLinkNoteUpdateDTO updateDTO) {
        ProfessionalProfile professional = getCurrentProfessional();
        ClientProfile client = clientProfileService.findById(patientId);
        
        com.vinda.vinda.model.entity.ProfessionalClientLink link = 
                clientLinkService.findByProfessionalAndClient(professional, client);
        
        if (link == null) {
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                    "ProfessionalClientLink not found for this professional and client");
        }
        
        clientLinkService.updateInternalNotes(link.getId(), updateDTO.getInternalNotes());
        return ResponseEntity.ok("Internal notes updated successfully");
    }

    @GetMapping("/schedule")
    public ResponseEntity<List<ScheduleResponseDTO>> getMySchedule() {
        ProfessionalProfile professional = getCurrentProfessional();
        List<ScheduleResponseDTO> schedule = scheduleService.getScheduleByProfessional(professional);
        return ResponseEntity.ok(schedule);
    }

    @PutMapping("/schedule")
    public ResponseEntity<String> updateMySchedule(
            @Valid @RequestBody ScheduleUpdateDTO updateDTO) {
        ProfessionalProfile professional = getCurrentProfessional();
        scheduleService.updateSchedule(professional, updateDTO.getBlocks());
        return ResponseEntity.ok("Schedule updated successfully");
    }

    @GetMapping("/appointments")
    public ResponseEntity<PageResponseDTO<AppointmentResponseDTO>> getMyAppointments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long companyId, // ✅ NUEVO: Filtro por empresa
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ProfessionalProfile professional = getCurrentProfessional();
        
        // Validate pagination parameters
        if (page < 0) page = 0;
        if (size < 1) size = 20;
        if (size > 100) size = 100; // Max 100 items per page
        
        Pageable pageable = PageRequest.of(page, size, Sort.by("startAt").ascending());
        
        Page<AppointmentResponseDTO> appointmentsPage;
        
        // ✅ ARQUITECTURA V1.0: Soportar filtro por empresa para multi-tenant
        if (companyId != null) {
            // Obtener la empresa
            com.vinda.vinda.model.entity.Company company = companyRepository.findById(companyId)
                    .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Company", companyId));
            
            // ✅ VALIDACIÓN MULTI-TENANT: Verificar que el profesional esté asignado a esta empresa
            assignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company)
                    .orElseThrow(() -> new com.vinda.vinda.exception.UnauthorizedException(
                            "Professional is not assigned to company " + companyId));
            
            // Búsqueda con filtro de empresa
            if (startDate != null && endDate != null) {
                appointmentsPage = appointmentService.getAppointmentsByProfessionalAndCompanyAndDateRange(
                        professional, company, startDate, endDate, status, pageable);
            } else if (date != null) {
                // Para un día específico con empresa, usar rango de 1 día
                appointmentsPage = appointmentService.getAppointmentsByProfessionalAndCompanyAndDateRange(
                        professional, company, date, date, status, pageable);
            } else {
                // Sin rango de fechas, usar próximos 3 meses
                LocalDate now = LocalDate.now();
                LocalDate threeMonthsLater = now.plusMonths(3);
                appointmentsPage = appointmentService.getAppointmentsByProfessionalAndCompanyAndDateRange(
                        professional, company, now, threeMonthsLater, status, pageable);
            }
        } else {
            // Sin filtro de empresa (retornar todas)
            if (startDate != null && endDate != null) {
                // Búsqueda por rango de fechas
                appointmentsPage = appointmentService.getAppointmentsByProfessionalAndDateRange(
                        professional, startDate, endDate, status, pageable);
            } else if (date != null) {
                // Búsqueda por fecha específica (compatibilidad)
                appointmentsPage = appointmentService.getAppointmentsByProfessionalAndDate(
                        professional, date, pageable);
            } else {
                // Sin filtro de fecha
                appointmentsPage = appointmentService.getAppointmentsByProfessional(
                        professional, pageable);
            }
        }
        
        PageResponseDTO<AppointmentResponseDTO> response = PageResponseDTO.<AppointmentResponseDTO>builder()
                .content(appointmentsPage.getContent())
                .page(appointmentsPage.getNumber())
                .size(appointmentsPage.getSize())
                .totalElements(appointmentsPage.getTotalElements())
                .totalPages(appointmentsPage.getTotalPages())
                .first(appointmentsPage.isFirst())
                .last(appointmentsPage.isLast())
                .hasNext(appointmentsPage.hasNext())
                .hasPrevious(appointmentsPage.hasPrevious())
                .build();
        
        return ResponseEntity.ok(response);
    }

    /**
     * ✅ V20.1: Obtiene un appointment por ID para el profesional.
     * Retorna datos completos incluyendo clientNames, capacidad, etc.
     * Necesario para modal de detalles en calendario profesional.
     */
    @GetMapping("/appointments/{appointmentId}")
    public ResponseEntity<AppointmentResponseDTO> getAppointmentById(
            @PathVariable Long appointmentId) {
        ProfessionalProfile professional = getCurrentProfessional();
        
        log.debug("Professional {} requesting appointment {}", professional.getId(), appointmentId);
        
        // Obtener appointment (pasar professional y null para client)
        AppointmentResponseDTO appointment = appointmentService.getAppointmentById(
                appointmentId, professional, null);
        
        // ✅ VALIDACIÓN: Verificar que el profesional sea el dueño del appointment.
        // getProfessionalId() puede ser null (appointments AVAILABLE sin profesional asignado)
        // → en ese caso getAppointmentById ya lanzó EntityNotFoundException arriba.
        if (appointment.getProfessionalId() == null || 
                !appointment.getProfessionalId().equals(professional.getId())) {
            log.warn("Professional {} attempted to access appointment {} belonging to professional {}", 
                    professional.getId(), appointmentId, appointment.getProfessionalId());
            throw new com.vinda.vinda.exception.UnauthorizedException(
                    "You do not have permission to view this appointment");
        }
        
        return ResponseEntity.ok(appointment);
    }

    @PostMapping("/appointments")
    public ResponseEntity<AppointmentResponseDTO> createAppointment(
            @Valid @RequestBody AppointmentCreateDTO createDTO) {
        ProfessionalProfile professional = getCurrentProfessional();
        ClientProfile client = clientProfileService.findById(createDTO.getPatientId());
        
        // Verificar que el cliente esté vinculado
        if (!clientLinkService.isClientLinked(professional, client)) {
            throw new IllegalStateException("Client is not linked to the professional");
        }
        
        // V1.0: Service es opcional para compatibilidad
        AppointmentResponseDTO appointment = appointmentService.createAppointment(
                professional,
                client,
                null, // service (opcional)
                createDTO.getStartAt(),
                createDTO.getEndAt(),
                AppointmentStatus.CONFIRMED,
                createDTO.getModality(),
                com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL
        );
        
        return ResponseEntity.status(HttpStatus.CREATED).body(appointment);
    }

    @PatchMapping("/appointments/{id}/confirm")
    public ResponseEntity<AppointmentResponseDTO> confirmAppointment(
            @PathVariable Long id) {
        ProfessionalProfile professional = getCurrentProfessional();
        
        // ✅ V12+: Verificar que el turno pertenezca al profesional usando FK directo
        com.vinda.vinda.model.entity.Appointment appointment = appointmentService.findById(id);
        if (appointment.getProfessional() == null || 
            !appointment.getProfessional().getId().equals(professional.getId())) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", id);
        }
        
        AppointmentResponseDTO response = appointmentService.confirmAppointment(id);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/appointments/{id}/cancel")
    public ResponseEntity<AppointmentResponseDTO> cancelAppointment(
            @PathVariable Long id,
            @RequestBody(required = false) AppointmentCancelDTO cancelDTO) {
        ProfessionalProfile professional = getCurrentProfessional();
        
        // ✅ V12+: Verificar que el turno pertenezca al profesional usando FK directo
        com.vinda.vinda.model.entity.Appointment appointment = appointmentService.findById(id);
        if (appointment.getProfessional() == null || 
            !appointment.getProfessional().getId().equals(professional.getId())) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", id);
        }
        
        String reason = cancelDTO != null ? cancelDTO.getCancellationReason() : null;
        AppointmentResponseDTO response = appointmentService.cancelAppointment(id, reason, com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL);
        return ResponseEntity.ok(response);
    }

    /**
     * Marca un turno como NO_SHOW (cliente no se presentó).
     * Opcionalmente justificado (sin strike) y con nota explicativa.
     * PATCH /api/professional/appointments/{id}/no-show
     */
    @PatchMapping("/appointments/{id}/no-show")
    public ResponseEntity<AppointmentResponseDTO> markNoShow(
            @PathVariable Long id,
            @RequestBody(required = false) java.util.Map<String, Object> body) {
        ProfessionalProfile professional = getCurrentProfessional();

        com.vinda.vinda.model.entity.Appointment appointment = appointmentService.findById(id);
        if (appointment.getProfessional() == null ||
            !appointment.getProfessional().getId().equals(professional.getId())) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", id);
        }
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED &&
            appointment.getStatus() != AppointmentStatus.COMPLETED) {
            throw new IllegalStateException("Solo se pueden marcar como NO_SHOW los turnos CONFIRMED o COMPLETED");
        }

        boolean justified = body != null && Boolean.TRUE.equals(body.get("justified"));
        String note = body != null ? (String) body.get("note") : null;

        appointment.setStatus(AppointmentStatus.NO_SHOW);
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        appointment.setCancelledAt(TimezoneUtils.nowDateTimeFallback());
        appointment.setCancellationReason("No se presentó al turno");
        appointment.setNoShowJustified(justified);
        appointment.setNoShowNote(note);

        AppointmentResponseDTO response = appointmentService.saveAndMap(appointment);

        if (!justified && appointment.getCompany() != null) {
            com.vinda.vinda.model.entity.ClientProfile strikeTarget = resolveStrikeTarget(appointment);
            if (strikeTarget != null) {
                strikeService.addNoShowStrike(
                        strikeTarget,
                        appointment.getCompany(),
                        "No se presentó al turno del " + appointment.getDate() + " a las " + appointment.getStartTime(),
                        appointment.getBookedForFamilyMember()
                );
            }
        }

        log.info("Appointment {} marked as NO_SHOW by professional {} (justified={})",
                id, professional.getId(), justified);
        return ResponseEntity.ok(response);
    }

    /**
     * Marca un turno pasado como COMPLETED (asistió).
     * También sirve para revertir un NO_SHOW incorrecto.
     * PATCH /api/professional/appointments/{id}/mark-attended
     */
    @PatchMapping("/appointments/{id}/mark-attended")
    public ResponseEntity<AppointmentResponseDTO> markAttended(@PathVariable Long id) {
        ProfessionalProfile professional = getCurrentProfessional();

        com.vinda.vinda.model.entity.Appointment appointment = appointmentService.findById(id);
        if (appointment.getProfessional() == null ||
            !appointment.getProfessional().getId().equals(professional.getId())) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", id);
        }
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED &&
            appointment.getStatus() != AppointmentStatus.NO_SHOW) {
            throw new IllegalStateException("Solo se pueden marcar como asistidos los turnos CONFIRMED o NO_SHOW");
        }

        boolean wasNoShowWithStrike = appointment.getStatus() == AppointmentStatus.NO_SHOW
                && (appointment.getNoShowJustified() == null || !appointment.getNoShowJustified());

        appointment.setStatus(AppointmentStatus.COMPLETED);
        appointment.setNoShowJustified(null);
        appointment.setNoShowNote(null);

        AppointmentResponseDTO response = appointmentService.saveAndMap(appointment);

        if (wasNoShowWithStrike && appointment.getClient() != null && appointment.getCompany() != null) {
            strikeService.removeLastNoShowStrike(
                    appointment.getClient(),
                    appointment.getCompany()
            );
        }

        // Grant loyalty stamp for completed appointment
        try {
            loyaltyService.grantStampForCompletedAppointment(appointment);
        } catch (Exception e) {
            log.warn("Failed to grant loyalty stamp for appointment {}: {}", id, e.getMessage());
        }

        log.info("Appointment {} marked as COMPLETED (attended) by professional {}", id, professional.getId());
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/appointments/{id}/payment")
    public ResponseEntity<AppointmentResponseDTO> updatePayment(
            @PathVariable Long id,
            @Valid @RequestBody MarkAppointmentPaymentRequestDTO dto) {
        ProfessionalProfile professional = getCurrentProfessional();
        com.vinda.vinda.model.entity.Appointment appointment = appointmentService.findById(id);
        if (appointment.getProfessional() == null ||
            !appointment.getProfessional().getId().equals(professional.getId())) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", id);
        }
        AppointmentResponseDTO response = appointmentService.updatePayment(id, dto, appointment.getCompany());
        log.info("Appointment {} payment updated by professional {}", id, professional.getId());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/schedule/exceptions")
    public ResponseEntity<ScheduleExceptionResponseDTO> createScheduleException(
            @Valid @RequestBody ScheduleExceptionCreateDTO createDTO) {
        ProfessionalProfile professional = getCurrentProfessional();
        ScheduleExceptionResponseDTO exception = scheduleExceptionService.createException(professional, createDTO);
        return ResponseEntity.status(HttpStatus.CREATED).body(exception);
    }

    @DeleteMapping("/schedule/exceptions/{id}")
    public ResponseEntity<Void> deleteScheduleException(
            @PathVariable Long id) {
        ProfessionalProfile professional = getCurrentProfessional();
        scheduleExceptionService.deleteException(id, professional);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/schedule/exceptions")
    public ResponseEntity<List<ScheduleExceptionResponseDTO>> getScheduleExceptions(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        ProfessionalProfile professional = getCurrentProfessional();
        
        if (date != null) {
            List<ScheduleExceptionResponseDTO> exceptions = scheduleExceptionService
                    .getExceptionsByDate(professional, date);
            return ResponseEntity.ok(exceptions);
        }
        
        // If no date, return empty list (could extend to date range in future)
        return ResponseEntity.ok(List.of());
    }

    @GetMapping("/availability/slots")
    public ResponseEntity<AvailableSlotsResponseDTO> getAvailableSlots(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false, defaultValue = "45") Integer slotMinutes) {
        ProfessionalProfile professional = getCurrentProfessional();
        
        // Get default slot minutes from professional profile if not provided
        if (slotMinutes == null || slotMinutes <= 0) {
            slotMinutes = professional.getDefaultSlotMinutes();
        }
        
        List<com.vinda.vinda.model.dto.schedule.AvailableSlotDTO> slots = 
                availabilityService.getAvailableSlots(professional, date, slotMinutes);
        
        AvailableSlotsResponseDTO response = AvailableSlotsResponseDTO.builder()
                .date(date)
                .slots(slots)
                .slotMinutes(slotMinutes)
                .build();
        
        return ResponseEntity.ok(response);
    }

    @PutMapping("/settings/min-hours")
    public ResponseEntity<ProfessionalResponseDTO> updateMinHours(
            @RequestParam Integer minHours) {
        ProfessionalProfile professional = getCurrentProfessional();
        ProfessionalResponseDTO response = professionalProfileService
                .updateMinHoursBeforeChangeOrCancel(professional.getId(), minHours);
        return ResponseEntity.ok(response);
    }

    /**
     * ❌ DEPRECADO V1.1+: room_schedule_templates fue eliminada
     * 
     * Ahora los horarios de salas se obtienen desde /all-schedules
     * que incluye ProfessionalSchedule con source='ROOM_ASSIGNMENT'
     * 
     * @deprecated Usar GET /api/professional/all-schedules en su lugar
     */
    @Deprecated
    @GetMapping("/room-schedule-templates")
    public ResponseEntity<?> getRoomScheduleTemplates() {
        log.warn("DEPRECATED: /room-schedule-templates endpoint called. Use /all-schedules instead");
        return ResponseEntity.status(410) // 410 Gone
                .body("This endpoint is deprecated. Use GET /api/professional/all-schedules instead");
    }

    @Operation(
            summary = "Obtener horarios completos del profesional en todas las empresas",
            description = "Retorna los horarios propios, horarios de salas asignadas y appointments del profesional en todas las empresas donde trabaja, con colores diferenciados por empresa."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Horarios obtenidos exitosamente"),
            @ApiResponse(responseCode = "401", description = "No autenticado"),
            @ApiResponse(responseCode = "404", description = "Profesional no encontrado")
    })
    @GetMapping("/all-schedules")
    public ResponseEntity<List<com.vinda.vinda.model.dto.schedule.CompleteProfessionalScheduleDTO>> getAllSchedules(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long companyId) { // NUEVO: Filtro opcional por empresa
        log.info("Getting all schedules for current professional from {} to {} (companyId filter: {})", 
                startDate, endDate, companyId);
        ProfessionalProfile professional = getCurrentProfessional();
        
        List<com.vinda.vinda.model.dto.schedule.CompleteProfessionalScheduleDTO> schedules;
        
        if (companyId != null) {
            // Filtrar por empresa específica
            schedules = scheduleManagementService.getAllSchedulesForProfessional(
                    professional, startDate, endDate, companyId);
        } else {
            // Sin filtro, retornar todas las empresas
            schedules = scheduleManagementService.getAllSchedulesForProfessional(
                    professional, startDate, endDate);
        }
        
        return ResponseEntity.ok(schedules);
    }

    private com.vinda.vinda.model.entity.ClientProfile resolveStrikeTarget(
            com.vinda.vinda.model.entity.Appointment appointment) {
        com.vinda.vinda.model.entity.ClientProfile ownerClient = appointment.getClient();
        com.vinda.vinda.model.entity.FamilyMember bookedFor = appointment.getBookedForFamilyMember();
        if (bookedFor == null) return ownerClient;
        if (bookedFor.hasLinkedAccount()) {
            return clientProfileService.findByUserAccountOptional(bookedFor.getLinkedUser())
                    .orElse(ownerClient);
        }
        return ownerClient;
    }
}

