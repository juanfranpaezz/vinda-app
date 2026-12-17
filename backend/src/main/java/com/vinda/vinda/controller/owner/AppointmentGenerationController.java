package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsDTO;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsResponseDTO;
import com.vinda.vinda.model.dto.appointment.SingleAppointmentDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.AppointmentGenerationService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.WaitlistService;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Controller para generación masiva de appointments (turnos disponibles).
 * 
 * Simplifica la arquitectura eliminando templates y creando appointments directamente.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/rooms/{roomId}/appointments")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class AppointmentGenerationController {

    private final AppointmentGenerationService appointmentGenerationService;
    private final WaitlistService               waitlistService;
    private final AccessControlService          accessControlService;
    private final SecurityUtils                 securityUtils;
    private final UserAccountService            userAccountService;
    private final RoomRepository                roomRepository;
    private final TenantFilterManager           tenantFilterManager;

    private void validateRoomOwnership(Long roomId) {
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new EntityNotFoundException("Room", roomId));
        Company company = room.getBranch().getCompany();
        UserAccount user = userAccountService.findById(securityUtils.getCurrentUserId());
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER para generación de turnos
        accessControlService.validateAnyRoleInCompany(user, company, com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(company.getId());
    }

    /**
     * Genera appointments masivamente para una sala.
     * 
     * POST /api/owner/rooms/123/appointments/generate
     */
    @PostMapping("/generate")
    public ResponseEntity<GenerateAppointmentsResponseDTO> generateAppointments(
            @PathVariable Long roomId,
            @Valid @RequestBody GenerateAppointmentsDTO dto) {
        
        validateRoomOwnership(roomId);
        log.info("=".repeat(80));
        log.info("Request to generate appointments for room {}", roomId);
        log.info("Professional IDs: {}", dto.getProfessionalIds());
        log.info("Days of week: {}", dto.getDaysOfWeek());
        log.info("Time: {} - {}", dto.getStartTime(), dto.getEndTime());
        log.info("Slot duration: {} minutes", dto.getSlotDurationMinutes());
        log.info("Valid from: {} to: {}", dto.getValidFrom(), dto.getValidUntil());
        log.info("Force overwrite: {}", dto.getForceOverwrite());
        
        if (dto.getProfessionalDecisions() != null && !dto.getProfessionalDecisions().isEmpty()) {
            log.info("Professional decisions present for {} professionals", dto.getProfessionalDecisions().size());
            dto.getProfessionalDecisions().forEach((profId, decision) -> {
                log.info("  Professional {}: action={}, toDelete={}, toCreate={}, blocked={}", 
                        profId, 
                        decision.getAction(),
                        decision.getAppointmentsToDelete() != null ? decision.getAppointmentsToDelete().size() : 0,
                        decision.getAppointmentsToCreate() != null ? decision.getAppointmentsToCreate().size() : 0,
                        decision.getAppointmentsBlocked() != null ? decision.getAppointmentsBlocked().size() : 0);
            });
        } else {
            log.info("No professional decisions provided");
        }
        log.info("=".repeat(80));
        
        GenerateAppointmentsResponseDTO response = appointmentGenerationService.generateAppointments(roomId, dto);

        // Notificar waitlist de forma asíncrona si se crearon turnos
        if (response.getTotalAppointmentsCreated() > 0) {
            waitlistService.notifyWaitlistAfterGeneration(roomId);
        }

        return ResponseEntity.ok(response);
    }

    /**
     * Vista previa de generación (sin crear appointments).
     * 
     * POST /api/owner/rooms/123/appointments/preview
     */
    @PostMapping("/preview")
    public ResponseEntity<GenerateAppointmentsResponseDTO> previewGeneration(
            @PathVariable Long roomId,
            @Valid @RequestBody GenerateAppointmentsDTO dto) {
        
        validateRoomOwnership(roomId);
        log.info("Request to preview appointment generation for room {}", roomId);
        GenerateAppointmentsResponseDTO response = appointmentGenerationService.previewGeneration(roomId, dto);
        return ResponseEntity.ok(response);
    }

    /**
     * Elimina appointments de un lote.
     * 
     * DELETE /api/owner/rooms/123/appointments/batch/abc-123-def
     */
    @DeleteMapping("/batch/{batchId}")
    public ResponseEntity<String> deleteBatch(
            @PathVariable Long roomId,
            @PathVariable String batchId) {
        
        validateRoomOwnership(roomId);
        log.info("Request to delete appointments batch {} for room {}", batchId, roomId);
        int deleted = appointmentGenerationService.deleteAppointmentsByBatch(roomId, batchId);
        return ResponseEntity.ok(String.format("Se eliminaron %d turnos del lote %s", deleted, batchId));
    }
    
    /**
     * Crea un appointment único (fecha + hora específica).
     * 
     * POST /api/owner/rooms/123/appointments/single
     */
    @PostMapping("/single")
    public ResponseEntity<GenerateAppointmentsResponseDTO> createSingleAppointment(
            @PathVariable Long roomId,
            @Valid @RequestBody SingleAppointmentDTO dto) {
        
        validateRoomOwnership(roomId);
        log.info("Request to create single appointment for room {} on date {}", roomId, dto.getDate());
        GenerateAppointmentsResponseDTO response = appointmentGenerationService.createSingleAppointment(roomId, dto);
        return ResponseEntity.ok(response);
    }

    /**
     * Vista previa de edición masiva de appointments.
     * 
     * POST /api/owner/rooms/123/appointments/bulk-edit/preview
     */
    @PostMapping("/bulk-edit/preview")
    public ResponseEntity<com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO> previewBulkEdit(
            @PathVariable Long roomId,
            @Valid @RequestBody com.vinda.vinda.model.dto.appointment.BulkEditRequestDTO request) {
        
        validateRoomOwnership(roomId);
        log.info("Request to preview bulk edit for room {}", roomId);
        com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO response = 
            appointmentGenerationService.previewBulkEdit(roomId, request);
        return ResponseEntity.ok(response);
    }

    /**
     * Aplica edición masiva de appointments.
     * 
     * POST /api/owner/rooms/123/appointments/bulk-edit
     */
    @PostMapping("/bulk-edit")
    public ResponseEntity<com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO> applyBulkEdit(
            @PathVariable Long roomId,
            @Valid @RequestBody com.vinda.vinda.model.dto.appointment.BulkEditRequestDTO request) {
        
        validateRoomOwnership(roomId);
        log.info("Request to apply bulk edit for room {}", roomId);
        com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO response = 
            appointmentGenerationService.applyBulkEdit(roomId, request);
        return ResponseEntity.ok(response);
    }
}

