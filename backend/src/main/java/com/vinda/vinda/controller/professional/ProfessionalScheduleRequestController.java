package com.vinda.vinda.controller.professional;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.dto.ScheduleChangeRequestDTO;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ScheduleManagementService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Controlador para gestión de solicitudes de cambio de horarios (professional).
 */
@Slf4j
@RestController
@RequestMapping("/api/professional/schedule-requests")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_PROFESSIONAL)
@Tag(name = "Professional - Solicitudes de Horarios", description = "Endpoints para que profesionales gestionen solicitudes de cambio de horarios")
@SecurityRequirement(name = "Bearer Authentication")
public class ProfessionalScheduleRequestController {

    private final ScheduleManagementService scheduleManagementService;
    private final ProfessionalProfileService professionalProfileService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    @GetMapping("/pending")
    @Operation(summary = "Obtener solicitudes pendientes",
               description = "Retorna todas las solicitudes de cambio de horarios pendientes de aprobación. Requiere que el usuario sea un profesional.")
    public ResponseEntity<List<ScheduleChangeRequestDTO>> getPendingRequests() {

        Long userId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.debug("Professional {} requesting pending schedule change requests", currentUserEmail);

        UserAccount userAccount = userAccountService.findById(userId);
        ProfessionalProfile professional;
        try {
            professional = professionalProfileService.findByUserAccount(userAccount);
        } catch (EntityNotFoundException e) {
            log.warn("User {} passed auth but has no ProfessionalProfile — returning 403", currentUserEmail);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        List<ScheduleChangeRequestDTO> requests = scheduleManagementService
            .getPendingRequests(professional.getId());

        return ResponseEntity.ok(requests);
    }

    @GetMapping("/{requestId}")
    @Operation(summary = "Obtener detalles de una solicitud",
               description = "Retorna detalles completos de una solicitud específica. Requiere que el usuario sea un profesional y que la solicitud sea suya.")
    public ResponseEntity<ScheduleChangeRequestDTO> getRequestDetails(
            @PathVariable Long requestId) {

        Long userId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.debug("Professional {} requesting details of schedule request {}",
                  currentUserEmail, requestId);

        UserAccount userAccount = userAccountService.findById(userId);
        ProfessionalProfile professional;
        try {
            professional = professionalProfileService.findByUserAccount(userAccount);
        } catch (EntityNotFoundException e) {
            log.warn("User {} passed auth but has no ProfessionalProfile — returning 403", currentUserEmail);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        
        List<ScheduleChangeRequestDTO> allRequests = scheduleManagementService
            .getPendingRequests(professional.getId());
        
        return allRequests.stream()
            .filter(req -> req.getId().equals(requestId))
            .findFirst()
            .map(ResponseEntity::ok)
            .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{requestId}/approve")
    @Operation(summary = "Aprobar solicitud de cambio de horarios",
               description = "Aprueba una solicitud y aplica los cambios al horario. Requiere que el usuario sea un profesional y que la solicitud sea suya.")
    public ResponseEntity<Map<String, String>> approveRequest(
            @PathVariable Long requestId,
            @RequestBody(required = false) Map<String, String> body) {

        Long userId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.info("Professional {} approving schedule change request {}",
                 currentUserEmail, requestId);

        UserAccount userAccount = userAccountService.findById(userId);
        ProfessionalProfile professional;
        try {
            professional = professionalProfileService.findByUserAccount(userAccount);
        } catch (EntityNotFoundException e) {
            log.warn("User {} passed auth but has no ProfessionalProfile — returning 403", currentUserEmail);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        
        String responseMessage = body != null ? body.get("message") : null;
        
        scheduleManagementService.approveScheduleChange(
            requestId, 
            professional.getId(), 
            responseMessage
        );
        
        return ResponseEntity.ok(Map.of(
            "success", "true",
            "message", "Solicitud aprobada exitosamente"
        ));
    }

    @PostMapping("/{requestId}/reject")
    @Operation(summary = "Rechazar solicitud de cambio de horarios",
               description = "Rechaza una solicitud y no aplica los cambios. Requiere que el usuario sea un profesional y que la solicitud sea suya.")
    public ResponseEntity<Map<String, String>> rejectRequest(
            @PathVariable Long requestId,
            @RequestBody(required = false) Map<String, String> body) {

        Long userId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.info("Professional {} rejecting schedule change request {}",
                 currentUserEmail, requestId);

        UserAccount userAccount = userAccountService.findById(userId);
        ProfessionalProfile professional;
        try {
            professional = professionalProfileService.findByUserAccount(userAccount);
        } catch (EntityNotFoundException e) {
            log.warn("User {} passed auth but has no ProfessionalProfile — returning 403", currentUserEmail);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        
        String responseMessage = body != null ? body.get("message") : null;
        
        scheduleManagementService.rejectScheduleChange(
            requestId, 
            professional.getId(), 
            responseMessage
        );
        
        return ResponseEntity.ok(Map.of(
            "success", "true",
            "message", "Solicitud rechazada exitosamente"
        ));
    }
}

