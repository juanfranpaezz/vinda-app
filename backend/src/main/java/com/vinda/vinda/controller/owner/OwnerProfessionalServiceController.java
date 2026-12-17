package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.professional.AssignServiceRequestDTO;
import com.vinda.vinda.model.dto.service.RemoveServiceResult;
import com.vinda.vinda.model.dto.service.ServiceResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.ProfessionalServiceService;
import com.vinda.vinda.service.ServiceService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.mapper.ServiceMapper;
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
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Endpoints para gestión de servicios de profesionales (Owner).
 * 
 * @author VINDA Team
 * @since 2026-01-19 (V17)
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/professionals/{professionalId}/services")
@RequiredArgsConstructor
@Tag(name = "Owner - Professional Services", description = "Gestión de servicios asignados a profesionales")
public class OwnerProfessionalServiceController {

    private final ProfessionalServiceService professionalServiceService;
    private final ProfessionalProfileService professionalProfileService;
    private final ServiceService serviceService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;
    private final ServiceMapper serviceMapper;
    private final AccessControlService accessControlService;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final TenantFilterManager tenantFilterManager;

    private void validateServiceCompanyAccess(Service service) {
        Company company = service.getCompany();
        UserAccount user = userAccountService.findById(securityUtils.getCurrentUserId());
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER para gestión de servicios
        accessControlService.validateAnyRoleInCompany(user, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(company.getId());
    }

    private void validateProfessionalAccess(Long professionalId) {
        UserAccount user = userAccountService.findById(securityUtils.getCurrentUserId());
        ProfessionalProfile prof = professionalProfileService.findById(professionalId);
        java.util.List<ProfessionalCompanyAssignment> assignments =
                professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);
        // Q-O3=C: SUPERVISOR puede ver servicios de profesionales de su empresa (mismo que OWNER)
        boolean hasAccess = assignments.stream()
                .anyMatch(a -> accessControlService.hasAnyRoleInCompany(
                        user, a.getCompany(), UserRole.OWNER, UserRole.SUPERVISOR));
        if (!hasAccess) {
            throw new UnauthorizedException("No tienes acceso a los servicios de este profesional");
        }
    }

    @PostMapping
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Asignar servicio a profesional",
               description = "Asigna un servicio a un profesional. El owner puede asignar servicios de su empresa.")
    public ResponseEntity<Void> assignService(
            @PathVariable Long professionalId,
            @Valid @RequestBody AssignServiceRequestDTO request,
            Authentication authentication) {

        log.info("Assigning service {} to professional {}", request.getServiceId(), professionalId);

        // ✅ FIX: Usar SecurityUtils y UserAccountService para obtener el usuario correctamente
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new IllegalStateException("User not authenticated");
        }
        UserAccount owner = userAccountService.findById(userId);
        
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Service service = serviceService.getServiceById(request.getServiceId());

        validateServiceCompanyAccess(service);

        professionalServiceService.assignService(professional, service, owner);

        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/{serviceId}")
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Remover servicio de profesional",
               description = "✅ V18: Remueve servicio y gestiona appointments automáticamente. " +
                           "Elimina turnos sin reservas y reporta turnos con reservas que quedan huérfanos.")
    public ResponseEntity<RemoveServiceResult> removeService(
            @PathVariable Long professionalId,
            @PathVariable Long serviceId) {

        log.info("[INFO] [V18] Removing service {} from professional {} with appointment cleanup",
                serviceId, professionalId);

        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Service service = serviceService.getServiceById(serviceId);
        validateServiceCompanyAccess(service);

        RemoveServiceResult result = professionalServiceService.removeService(professional, service);

        log.info("[OK] Removal completed: {}", result.getMessage());
        
        return ResponseEntity.ok(result);
    }
    
    @GetMapping("/{serviceId}/removal-preview")
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Preview de remoción de servicio",
               description = "✅ V18: Obtiene información sobre qué pasará si se remueve el servicio. " +
                           "NO ejecuta la remoción, solo retorna la información de impacto.")
    public ResponseEntity<RemoveServiceResult> previewRemoval(
            @PathVariable Long professionalId,
            @PathVariable Long serviceId) {

        log.info("🔍 [V18] Previewing removal of service {} from professional {}", 
                serviceId, professionalId);

        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Service service = serviceService.getServiceById(serviceId);
        validateServiceCompanyAccess(service);

        RemoveServiceResult preview = professionalServiceService.previewRemoval(professional, service);

        log.info("[OK] Preview completed: {} total appointments would be affected",
                preview.getTotalAffectedAppointments());
        
        return ResponseEntity.ok(preview);
    }

    @GetMapping
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @Operation(summary = "Listar servicios de profesional",
               description = "Obtiene todos los servicios activos asignados a un profesional")
    public ResponseEntity<List<ServiceResponseDTO>> getServices(@PathVariable Long professionalId) {
        log.info("Getting services for professional {}", professionalId);
        validateProfessionalAccess(professionalId);
        
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        List<Service> services = professionalServiceService.getActiveServices(professional);
        
        // ✅ FIX: Convertir a DTOs para evitar problemas de serialización con Hibernate
        List<ServiceResponseDTO> serviceDTOs = services.stream()
                .map(serviceMapper::toDTO)
                .collect(Collectors.toList());
        
        return ResponseEntity.ok(serviceDTOs);
    }
}

