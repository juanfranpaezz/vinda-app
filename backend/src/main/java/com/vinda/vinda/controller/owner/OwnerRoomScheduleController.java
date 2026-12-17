package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.assignment.*;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.batch.RoomBatchSummaryDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalResponseDTO;
import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.RoomAssignmentChangeRequest;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.Batch;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.ProfessionalRoomAssignmentService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;

/**
 * Controlador REST para gestión de horarios y asignaciones de salas por parte de Owners.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/rooms")
@RequiredArgsConstructor
@Tag(name = "Owner - Room Management", description = "Gestión de horarios y asignaciones de salas")
public class OwnerRoomScheduleController {

    private final ProfessionalRoomAssignmentService assignmentService;
    private final AccessControlService accessControlService;
    private final SecurityUtils securityUtils;
    private final com.vinda.vinda.service.UserAccountService userAccountService;
    private final com.vinda.vinda.repository.AppointmentRepository appointmentRepository;
    private final com.vinda.vinda.service.mapper.AppointmentMapper appointmentMapper;
    private final com.vinda.vinda.repository.BatchRepository batchRepository;
    private final com.vinda.vinda.repository.ProfessionalProfileRepository professionalProfileRepository;
    private final com.vinda.vinda.repository.RoomRepository roomRepository;
    private final TenantFilterManager tenantFilterManager;

    private void validateRoomAccess(Long roomId) {
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new EntityNotFoundException("Room", roomId));
        Company company = room.getBranch().getCompany();
        UserAccount user = userAccountService.findById(securityUtils.getCurrentUserId());
        accessControlService.validateAnyRoleInCompany(user, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(company.getId());
    }

    // ============================================================
    // Room Assignments
    // ============================================================

    @GetMapping("/{roomId}/assignments")
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Obtener asignaciones de profesionales a sala",
               description = "Lista todos los profesionales asignados a una sala específica")
    public ResponseEntity<List<RoomAssignmentResponseDTO>> getRoomAssignments(@PathVariable Long roomId) {
        validateRoomAccess(roomId);
        log.info("Getting assignments for room {}", roomId);
        
        List<ProfessionalRoomAssignment> assignments = assignmentService.getAssignmentsByRoom(roomId);
        List<RoomAssignmentResponseDTO> response = assignments.stream()
                .map(AssignmentMapper::toResponseDTO)
                .collect(Collectors.toList());
        
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{roomId}/assignments")
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Asignar profesional a sala",
               description = "Crea una nueva asignación de profesional. Se envía notificación al profesional para aceptar/rechazar.")
    public ResponseEntity<RoomAssignmentResponseDTO> createRoomAssignment(
            @PathVariable Long roomId,
            @Valid @RequestBody RoomAssignmentCreateDTO dto) {
        
        validateRoomAccess(roomId);
        log.info("Creating assignment for room {} and professional {}", roomId, dto.getProfessionalId());
        
        // Obtener usuario actual
        Long currentUserId = securityUtils.getCurrentUserId();
        UserAccount currentUser = userAccountService.findById(currentUserId);
        
        // Crear asignación
        ProfessionalRoomAssignment assignment = assignmentService.createAssignment(
                roomId,
                dto.getProfessionalId(),
                dto.getWeekday(),
                dto.getStartTime(),
                dto.getEndTime(),
                currentUser
        );
        
        RoomAssignmentResponseDTO response = AssignmentMapper.toResponseDTO(assignment);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/{roomId}/assignments/{assignmentId}")
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Cancelar asignación",
               description = "Cancela una asignación existente. Si estaba aceptada, se remueve del calendario del profesional.")
    public ResponseEntity<Void> deleteRoomAssignment(
            @PathVariable Long roomId,
            @PathVariable Long assignmentId) {
        
        validateRoomAccess(roomId);
        log.info("Cancelling assignment {}", assignmentId);
        
        Long currentUserId = securityUtils.getCurrentUserId();
        assignmentService.cancelAssignment(assignmentId, currentUserId);
        
        return ResponseEntity.noContent().build();
    }

    // ============================================================
    // Room Appointments & Professionals (NEW - V14)
    // ============================================================

    /**
     * GET /api/owner/rooms/{roomId}/appointments
     * 
     * Obtiene todos los appointments de una sala en un rango de fechas.
     * Usado por el frontend para visualizar la agenda de la sala.
     */
    @GetMapping("/{roomId}/appointments")
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Obtener appointments de una sala",
               description = "Lista todos los appointments (disponibles y reservados) de una sala")
    public ResponseEntity<List<AppointmentResponseDTO>> getRoomAppointments(
            @PathVariable Long roomId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        
        validateRoomAccess(roomId);
        log.info("Getting appointments for room {} from {} to {}", roomId, startDate, endDate);
        
        // Defaults: hoy a +3 meses
        if (startDate == null) {
            startDate = LocalDate.now();
        }
        if (endDate == null) {
            endDate = startDate.plusMonths(3);
        }
        
        List<Appointment> appointments = appointmentRepository.findByRoomIdAndDateRange(
                roomId, startDate, endDate);
        
        List<AppointmentResponseDTO> response = appointments.stream()
                .map(appointmentMapper::toDTO)
                .collect(Collectors.toList());
        
        log.info("Found {} appointments for room {}", response.size(), roomId);
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/owner/rooms/{roomId}/assigned-professionals
     * 
     * Obtiene la lista de profesionales asignados actualmente a una sala.
     * Útil para mostrar quiénes pueden dar turnos en esta sala.
     */
    @GetMapping("/{roomId}/assigned-professionals")
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Obtener profesionales disponibles para reasignar",
               description = "Lista todos los profesionales de la empresa para poder reasignar turnos")
    public ResponseEntity<List<ProfessionalResponseDTO>> getAssignedProfessionals(
            @PathVariable Long roomId) {
        
        validateRoomAccess(roomId);
        log.info("Getting available professionals for room {}", roomId);
        
        Room room = roomRepository.findById(roomId)
            .orElseThrow(() -> new EntityNotFoundException("Room", roomId));
        Company company = room.getBranch().getCompany();
        
        // Obtener TODOS los profesionales de la empresa
        List<com.vinda.vinda.model.entity.ProfessionalProfile> professionals = 
            professionalProfileRepository.findByCompany(company);
        
        // BUG FIX 2026-05-30 (G4 "Ver Horarios" empty state): el `id` canónico de
        // ProfessionalResponseDTO es ProfessionalProfile.id (NO UserAccount.id).
        // Pre-fix, este endpoint devolvía prof.getUserAccount().getId() en `id`,
        // que desalineaba con findByProfessionalIdAndCompanyIdAndIsActiveTrue
        // (espera ProfessionalProfile.id). Resultado: RoomScheduleModal hacía
        // dynamicSlotsAPI.getConfig(UserAccount.id) → 404 → frontend caía al
        // viewer clásico empty aunque las rules estuvieran guardadas.
        // `userAccountId` se expone aparte para consumers legacy que lo necesiten.
        List<ProfessionalResponseDTO> dtos = professionals.stream()
                .map(prof -> ProfessionalResponseDTO.builder()
                        .id(prof.getId())
                        .userAccountId(prof.getUserAccount() != null ? prof.getUserAccount().getId() : null)
                        .fullName(prof.getFullName())
                        .phone(prof.getPhone())
                        .bio(prof.getBio())
                        .defaultSlotMinutes(prof.getDefaultSlotMinutes())
                        .timezone(prof.getTimezone())
                        .createdAt(prof.getCreatedAt())
                        .updatedAt(prof.getUpdatedAt())
                        .build())
                .collect(Collectors.toList());
        
        log.info("Found {} professionals in company for reassignment", dtos.size());
        return ResponseEntity.ok(dtos);
    }

    // ============================================================
    // Room Batches (NEW - V1.0 FIX)
    // ============================================================

    /**
     * GET /api/owner/rooms/{roomId}/batches
     * 
     * Obtiene todos los batches de appointments de una sala con estadísticas.
     * Usado por RoomBatchesView del frontend para mostrar conjuntos de horarios.
     * 
     * @param roomId ID de la sala
     * @return Lista de batches con estadísticas de appointments
     */
    @GetMapping("/{roomId}/batches")
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Obtener batches de appointments de sala",
               description = "Lista todos los conjuntos de horarios (batches) de una sala con estadísticas")
    public ResponseEntity<List<RoomBatchSummaryDTO>> getRoomBatches(@PathVariable Long roomId) {
        validateRoomAccess(roomId);
        log.info("Getting batches for room {}", roomId);
        
        // Obtener batches distintos que tienen appointments en esta sala
        List<Batch> batches = batchRepository.findByRoomIdAndTypeAppointments(roomId);
        
        // Mapear a DTOs con estadísticas
        List<RoomBatchSummaryDTO> batchSummaries = batches.stream()
                .map(batch -> {
                    // Contar appointments del batch en esta sala
                    List<Appointment> appointments = appointmentRepository
                            .findByBatchIdAndRoomId(batch.getId(), roomId);
                    
                    int total = appointments.size();
                    int booked = (int) appointments.stream()
                            .filter(apt -> apt.getStatus() != AppointmentStatus.AVAILABLE)
                            .count();
                    int available = total - booked;
                    
                    // Obtener professional del batch (si existe)
                    Long professionalId = null;
                    String professionalName = null;
                    if (batch.getProfessional() != null) {
                        professionalId = batch.getProfessional().getId();
                        professionalName = batch.getProfessional().getFullName();
                    }
                    
                    return RoomBatchSummaryDTO.builder()
                            .batchId(batch.getId())
                            .batchName(batch.getName())
                            .totalAppointments(total)
                            .bookedAppointments(booked)
                            .availableAppointments(available)
                            .createdAt(batch.getCreatedAt())
                            .professionalId(professionalId)
                            .professionalName(professionalName)
                            .configJson(batch.getConfigJson())  // V15: Incluir config para edición
                            .build();
                })
                .collect(Collectors.toList());
        
        log.info("Found {} batches for room {}", batchSummaries.size(), roomId);
        return ResponseEntity.ok(batchSummaries);
    }
}

