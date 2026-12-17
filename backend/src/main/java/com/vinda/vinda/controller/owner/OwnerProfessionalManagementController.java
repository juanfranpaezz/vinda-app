package com.vinda.vinda.controller.owner;

import com.vinda.vinda.dto.*;
import com.vinda.vinda.model.dto.schedule.CompleteProfessionalScheduleDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.ScheduleManagementService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Controlador para gestión de horarios de profesionales por parte del owner/supervisor.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/professionals")
@RequiredArgsConstructor
@Tag(name = "Owner - Gestión de Profesionales", description = "Endpoints para que owners gestionen horarios de sus profesionales")
@SecurityRequirement(name = "Bearer Authentication")
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
// Todos los 9 endpoints reciben @RequestParam Long companyId (no required=false).
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class OwnerProfessionalManagementController {

    private final ScheduleManagementService scheduleManagementService;
    private final ProfessionalProfileService professionalProfileService;
    private final CompanyService companyService;
    private final UserAccountService userAccountService;
    private final com.vinda.vinda.service.ProfessionalCompanyAssignmentService assignmentService;
    private final AccessControlService accessControlService;
    private final SecurityUtils securityUtils;
    private final TenantFilterManager tenantFilterManager;

    @GetMapping
    @Operation(summary = "Obtener lista de profesionales de la empresa",
               description = "Retorna todos los profesionales activos en la empresa. Requiere rol OWNER o SUPERVISOR en la empresa.")
    public ResponseEntity<List<ProfessionalListItemDTO>> getCompanyProfessionals(
            @RequestParam Long companyId) {
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.debug("User {} requesting list of professionals for company {}", 
                  currentUserEmail, companyId);
        
        // ✅ FIX: Validar que el usuario tenga acceso a esta empresa con rol OWNER o SUPERVISOR
        UserAccount userAccount = userAccountService.findById(currentUserId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
        
        List<ProfessionalListItemDTO> professionals = scheduleManagementService
            .getCompanyProfessionals(companyId);
        
        return ResponseEntity.ok(professionals);
    }

    @GetMapping("/{professionalId}/details")
    @Operation(summary = "Obtener detalles completos de un profesional",
               description = "Retorna perfil, empresas donde trabaja, y permisos de gestión de horarios. Requiere rol OWNER o SUPERVISOR en la empresa.")
    public ResponseEntity<ProfessionalDetailDTO> getProfessionalDetails(
            @PathVariable Long professionalId,
            @RequestParam Long companyId) {
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.debug("User {} requesting details of professional {} in company {}", 
                  currentUserEmail, professionalId, companyId);
        
        // ✅ FIX: Validar que el usuario tenga acceso a esta empresa con rol OWNER o SUPERVISOR
        UserAccount userAccount = userAccountService.findById(currentUserId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
        
        ProfessionalDetailDTO details = scheduleManagementService
            .getProfessionalDetails(professionalId, companyId);
        
        return ResponseEntity.ok(details);
    }

    @GetMapping("/{professionalId}/complete-schedule")
    @Operation(summary = "Obtener horarios completos del profesional en la empresa",
               description = "Retorna todos los horarios (propios + salas asignadas) y appointments del profesional filtrados por empresa. Requiere rol OWNER o SUPERVISOR en la empresa.")
    public ResponseEntity<List<CompleteProfessionalScheduleDTO>> getCompleteSchedule(
            @PathVariable Long professionalId,
            @RequestParam Long companyId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.debug("User {} requesting complete schedule of professional {} from {} to {} in company {}", 
                  currentUserEmail, professionalId, startDate, endDate, companyId);
        
        // Validar acceso
        UserAccount userAccount = userAccountService.findById(currentUserId);
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
        
        // ✅ CAMBIO: Usar el mismo método que usa el professional con filtro de empresa
        //            Esto retorna List<DTO> con un solo elemento (la empresa filtrada)
        //            Garantiza que owner y professional vean EXACTAMENTE lo mismo
        List<CompleteProfessionalScheduleDTO> schedules = scheduleManagementService
            .getAllSchedulesForProfessional(professional, startDate, endDate, companyId);
        
        return ResponseEntity.ok(schedules);
    }

    @GetMapping("/{professionalId}/schedule-overview")
    @Operation(summary = "Obtener resumen de horarios del profesional",
               description = "Retorna horarios disponibles y turnos reservados en un rango de fechas. Requiere rol OWNER o SUPERVISOR en la empresa.")
    public ResponseEntity<ScheduleOverviewDTO> getScheduleOverview(
            @PathVariable Long professionalId,
            @RequestParam Long companyId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.debug("User {} requesting schedule overview of professional {} from {} to {} in company {}", 
                  currentUserEmail, professionalId, startDate, endDate, companyId);
        
        // ✅ FIX: Validar que el usuario tenga acceso a esta empresa con rol OWNER o SUPERVISOR
        UserAccount userAccount = userAccountService.findById(currentUserId);
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
        
        ScheduleOverviewDTO overview = scheduleManagementService
            .getProfessionalScheduleOverview(professional, company, startDate, endDate);
        
        return ResponseEntity.ok(overview);
    }

    @PutMapping("/{professionalId}/schedule")
    @Operation(summary = "Actualizar horarios del profesional",
               description = "Actualiza directo si tiene permisos, o crea solicitud si requiere aprobación. Requiere rol OWNER o SUPERVISOR en la empresa.")
    public ResponseEntity<ScheduleUpdateResultDTO> updateSchedule(
            @PathVariable Long professionalId,
            @RequestParam Long companyId,
            @RequestBody @Valid List<ScheduleBlockDTO> newSchedule) {
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.info("User {} updating schedule for professional {} in company {}", 
                 currentUserEmail, professionalId, companyId);
        
        // ✅ FIX: Validar que el usuario tenga acceso a esta empresa con rol OWNER o SUPERVISOR
        UserAccount userAccount = userAccountService.findById(currentUserId);
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
        
        ScheduleUpdateResultDTO result = scheduleManagementService
            .updateProfessionalSchedule(professional, company, userAccount, newSchedule);
        
        return ResponseEntity.ok(result);
    }

    @GetMapping("/{professionalId}/can-manage-directly")
    @Operation(summary = "Verificar si puede gestionar horarios directamente",
               description = "Retorna true si tiene permisos completos, false si requiere aprobación. Requiere rol OWNER o SUPERVISOR en la empresa.")
    public ResponseEntity<Boolean> canManageDirectly(
            @PathVariable Long professionalId,
            @RequestParam Long companyId) {
        
        Long currentUserId = securityUtils.getCurrentUserId();
        
        // ✅ FIX: Validar que el usuario tenga acceso a esta empresa con rol OWNER o SUPERVISOR
        UserAccount userAccount = userAccountService.findById(currentUserId);
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
        
        boolean canManage = scheduleManagementService.canManageScheduleDirectly(professional, company);
        
        return ResponseEntity.ok(canManage);
    }

    @GetMapping("/{professionalId}/schedule")
    @Operation(summary = "Obtener horarios ocupados del profesional",
               description = "Retorna los turnos reservados del profesional en un rango de fechas. Requiere rol OWNER o SUPERVISOR en la empresa.")
    public ResponseEntity<List<AppointmentSummaryDTO>> getOccupiedSchedule(
            @PathVariable Long professionalId,
            @RequestParam Long companyId,
            @RequestParam(required = false, defaultValue = "week") String range) {
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.debug("User {} requesting occupied schedule of professional {} with range {} in company {}", 
                  currentUserEmail, professionalId, range, companyId);
        
        // ✅ FIX: Validar que el usuario tenga acceso a esta empresa con rol OWNER o SUPERVISOR
        UserAccount userAccount = userAccountService.findById(currentUserId);
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
        
        List<AppointmentSummaryDTO> appointments = scheduleManagementService
            .getOccupiedSchedule(professional, company, range);
        
        return ResponseEntity.ok(appointments);
    }

    @DeleteMapping("/{professionalId}")
    @Operation(summary = "Desactivar profesional de la empresa",
               description = "Desactiva la asignación del profesional a la empresa (soft delete). Requiere rol OWNER o SUPERVISOR en la empresa.")
    public ResponseEntity<Void> deactivateProfessional(
            @PathVariable Long professionalId,
            @RequestParam Long companyId) {
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.info("User {} deactivating professional {} from company {}", 
                 currentUserEmail, professionalId, companyId);
        
        // ✅ FIX: Validar que el usuario tenga acceso a esta empresa con rol OWNER o SUPERVISOR
        UserAccount userAccount = userAccountService.findById(currentUserId);
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
        
        // Buscar la asignación
        com.vinda.vinda.model.entity.ProfessionalCompanyAssignment assignment = assignmentService
            .findByProfessionalAndCompany(professional, company)
            .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                "No existe asignación entre este profesional y la empresa"));
        
        // ✅ FIX: Validar que no sea el owner de la empresa (usando UserRoleAssignment)
        if (accessControlService.hasRoleInCompany(professional.getUserAccount(), company, UserRole.OWNER)) {
            log.warn("Attempt to deactivate company owner {} from company {}", 
                     professionalId, companyId);
            throw new com.vinda.vinda.exception.UnauthorizedException(
                "No se puede desactivar al owner de la empresa");
        }
        
        // Desactivar la asignación
        assignmentService.deactivate(assignment.getId());
        
        log.info("Professional {} deactivated from company {} successfully", 
                 professionalId, companyId);
        
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{professionalId}/schedule/from-pattern")
    @Operation(summary = "Generar horarios desde un patrón recurrente",
               description = "Genera automáticamente bloques de horario desde un patrón (días, horarios, duración). Requiere rol OWNER o SUPERVISOR en la empresa.")
    public ResponseEntity<SchedulePatternResponseDTO> generateScheduleFromPattern(
            @PathVariable Long professionalId,
            @RequestParam Long companyId,
            @RequestBody @Valid SchedulePatternRequestDTO pattern) {
        
        Long currentUserId = securityUtils.getCurrentUserId();
        String currentUserEmail = securityUtils.getCurrentUserEmail();
        log.info("User {} generating schedule from pattern for professional {} in company {}", 
                 currentUserEmail, professionalId, companyId);
        
        // ✅ FIX: Validar que el usuario tenga acceso a esta empresa con rol OWNER o SUPERVISOR
        UserAccount userAccount = userAccountService.findById(currentUserId);
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
        
        SchedulePatternResponseDTO response = scheduleManagementService
            .generateScheduleFromPattern(professional, company, userAccount, pattern);
        
        log.info("Pattern generated {} blocks for professional {}: {}", 
                 response.getTotalBlocks(), professionalId, response.getSummary());
        
        return ResponseEntity.ok(response);
    }
}

