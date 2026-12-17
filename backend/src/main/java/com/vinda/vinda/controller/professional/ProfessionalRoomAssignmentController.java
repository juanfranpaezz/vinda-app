package com.vinda.vinda.controller.professional;

import com.vinda.vinda.model.dto.assignment.*;
import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.RoomAssignmentChangeRequest;
import com.vinda.vinda.service.ProfessionalRoomAssignmentService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Controlador para gestión de asignaciones de sala por parte de profesionales.
 * 
 * Permite:
 * - Ver asignaciones pendientes
 * - Aceptar/rechazar asignaciones
 * - Solicitar cambios en asignaciones aceptadas
 */
@Slf4j
@RestController
@RequestMapping("/api/professional/room-assignments")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_PROFESSIONAL)
@Tag(name = "Professional - Room Assignments", description = "Gestión de asignaciones de sala")
public class ProfessionalRoomAssignmentController {

    private final ProfessionalRoomAssignmentService assignmentService;
    private final SecurityUtils securityUtils;

    @GetMapping("/pending")
    @Operation(summary = "Obtener asignaciones pendientes",
               description = "Lista asignaciones que requieren aceptación/rechazo")
    public ResponseEntity<List<RoomAssignmentResponseDTO>> getPendingAssignments() {
        Long professionalId = securityUtils.getCurrentProfileId();
        log.info("Getting pending assignments for professional {}", professionalId);
        
        List<ProfessionalRoomAssignment> assignments = assignmentService
                .getPendingAssignmentsByProfessional(professionalId);
        
        List<RoomAssignmentResponseDTO> response = assignments.stream()
                .map(AssignmentMapper::toResponseDTO)
                .collect(Collectors.toList());
        
        return ResponseEntity.ok(response);
    }

    @GetMapping("/accepted")
    @Operation(summary = "Obtener asignaciones aceptadas",
               description = "Lista asignaciones activas que están en el calendario")
    public ResponseEntity<List<RoomAssignmentResponseDTO>> getAcceptedAssignments() {
        Long professionalId = securityUtils.getCurrentProfileId();
        log.info("Getting accepted assignments for professional {}", professionalId);
        
        List<ProfessionalRoomAssignment> assignments = assignmentService
                .getAcceptedAssignmentsByProfessional(professionalId);
        
        List<RoomAssignmentResponseDTO> response = assignments.stream()
                .map(AssignmentMapper::toResponseDTO)
                .collect(Collectors.toList());
        
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{assignmentId}/accept")
    @Operation(summary = "Aceptar asignación",
               description = "Acepta la asignación y sincroniza horarios al calendario")
    public ResponseEntity<RoomAssignmentResponseDTO> acceptAssignment(@PathVariable Long assignmentId) {
        Long professionalId = securityUtils.getCurrentProfileId();
        log.info("Professional {} accepting assignment {}", professionalId, assignmentId);
        
        ProfessionalRoomAssignment assignment = assignmentService
                .acceptAssignment(assignmentId, professionalId);
        
        RoomAssignmentResponseDTO response = AssignmentMapper.toResponseDTO(assignment);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{assignmentId}/reject")
    @Operation(summary = "Rechazar asignación",
               description = "Rechaza la asignación con razón obligatoria")
    public ResponseEntity<RoomAssignmentResponseDTO> rejectAssignment(
            @PathVariable Long assignmentId,
            @Valid @RequestBody AssignmentRejectDTO rejectDTO) {
        
        Long professionalId = securityUtils.getCurrentProfileId();
        log.info("Professional {} rejecting assignment {}", professionalId, assignmentId);
        
        ProfessionalRoomAssignment assignment = assignmentService
                .rejectAssignment(assignmentId, professionalId, rejectDTO.getReason());
        
        RoomAssignmentResponseDTO response = AssignmentMapper.toResponseDTO(assignment);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{assignmentId}/request-change")
    @Operation(summary = "Solicitar cambio",
               description = "Solicita modificación o cancelación de asignación aceptada")
    public ResponseEntity<ChangeRequestResponseDTO> requestChange(
            @PathVariable Long assignmentId,
            @Valid @RequestBody ChangeRequestCreateDTO requestDTO) {
        
        Long professionalId = securityUtils.getCurrentProfileId();
        log.info("Professional {} requesting change for assignment {}", professionalId, assignmentId);
        
        RoomAssignmentChangeRequest request = assignmentService.requestChange(
                assignmentId,
                professionalId,
                requestDTO.getChangeType(),
                requestDTO.getRequestReason(),
                requestDTO.getProposedWeekday(),
                requestDTO.getProposedStartTime(),
                requestDTO.getProposedEndTime()
        );
        
        ChangeRequestResponseDTO response = AssignmentMapper.toResponseDTO(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/change-requests")
    @Operation(summary = "Ver mis solicitudes de cambio",
               description = "Lista todas las solicitudes de cambio del profesional")
    public ResponseEntity<List<ChangeRequestResponseDTO>> getMyChangeRequests(
            @RequestParam(required = false) String status) {
        
        Long professionalId = securityUtils.getCurrentProfileId();
        log.info("Getting change requests for professional {}", professionalId);
        
        List<RoomAssignmentChangeRequest> requests = assignmentService
                .getChangeRequestsByProfessional(professionalId);
        
        List<ChangeRequestResponseDTO> response = requests.stream()
                .map(AssignmentMapper::toResponseDTO)
                .collect(Collectors.toList());
        
        return ResponseEntity.ok(response);
    }
}

