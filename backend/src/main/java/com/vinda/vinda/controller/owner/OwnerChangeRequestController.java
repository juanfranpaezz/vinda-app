package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.assignment.AssignmentMapper;
import com.vinda.vinda.model.dto.assignment.ChangeRequestResponseDTO;
import com.vinda.vinda.model.dto.assignment.ChangeRequestReviewDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.RoomAssignmentChangeRequest;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.RoomAssignmentChangeRequestRepository;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.ProfessionalRoomAssignmentService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Controlador para gestión de solicitudes de cambio de asignaciones por parte de Owners.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/change-requests")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
@Tag(name = "Owner - Change Requests", description = "Gestión de solicitudes de cambio de asignaciones")
public class OwnerChangeRequestController {

    private final ProfessionalRoomAssignmentService assignmentService;
    private final AccessControlService accessControlService;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;
    private final CompanyRepository companyRepository;
    private final RoomAssignmentChangeRequestRepository changeRequestRepository;
    private final TenantFilterManager tenantFilterManager;

    private void validateCompanyAccess(Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));
        UserAccount user = userAccountService.findById(securityUtils.getCurrentUserId());
        accessControlService.validateAnyRoleInCompany(user, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
    }

    private void validateChangeRequestAccess(Long requestId) {
        RoomAssignmentChangeRequest request = changeRequestRepository.findById(requestId)
                .orElseThrow(() -> new EntityNotFoundException("ChangeRequest", requestId));
        Company company = request.getAssignment().getRoom().getBranch().getCompany();
        UserAccount user = userAccountService.findById(securityUtils.getCurrentUserId());
        accessControlService.validateAnyRoleInCompany(user, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(company.getId());
    }

    @GetMapping
    @Operation(summary = "Obtener solicitudes de cambio pendientes",
               description = "Lista todas las solicitudes de cambio pendientes de una empresa")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    public ResponseEntity<List<ChangeRequestResponseDTO>> getPendingChangeRequests(
            @RequestParam Long companyId) {
        
        validateCompanyAccess(companyId);
        log.info("Getting pending change requests for company {}", companyId);
        
        List<RoomAssignmentChangeRequest> requests = assignmentService.getPendingChangeRequestsByCompany(companyId);
        List<ChangeRequestResponseDTO> response = requests.stream()
                .map(AssignmentMapper::toResponseDTO)
                .collect(Collectors.toList());
        
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{requestId}/approve")
    @Operation(summary = "Aprobar solicitud de cambio",
               description = "Aprueba una solicitud y aplica el cambio automáticamente")
    public ResponseEntity<ChangeRequestResponseDTO> approveChangeRequest(
            @PathVariable Long requestId,
            @Valid @RequestBody(required = false) ChangeRequestReviewDTO reviewDTO) {
        
        validateChangeRequestAccess(requestId);
        log.info("Approving change request {}", requestId);
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String responseReason = reviewDTO != null ? reviewDTO.getResponseReason() : null;
        
        assignmentService.approveChangeRequest(requestId, currentUserId, responseReason);
        
        // Retornar request actualizada
        RoomAssignmentChangeRequest request = assignmentService.getPendingChangeRequests(requestId)
                .stream().findFirst().orElseThrow();
        
        ChangeRequestResponseDTO response = AssignmentMapper.toResponseDTO(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{requestId}/reject")
    @Operation(summary = "Rechazar solicitud de cambio",
               description = "Rechaza una solicitud sin aplicar cambios")
    public ResponseEntity<ChangeRequestResponseDTO> rejectChangeRequest(
            @PathVariable Long requestId,
            @Valid @RequestBody ChangeRequestReviewDTO reviewDTO) {
        
        validateChangeRequestAccess(requestId);
        log.info("Rejecting change request {}", requestId);
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String responseReason = reviewDTO != null ? reviewDTO.getResponseReason() : 
                "Solicitud rechazada sin razón específica";
        
        assignmentService.rejectChangeRequest(requestId, currentUserId, responseReason);
        
        // Retornar request actualizada
        RoomAssignmentChangeRequest request = assignmentService.getPendingChangeRequests(requestId)
                .stream().findFirst().orElseThrow();
        
        ChangeRequestResponseDTO response = AssignmentMapper.toResponseDTO(request);
        return ResponseEntity.ok(response);
    }
}

