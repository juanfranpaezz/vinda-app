package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.scheduleset.*;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleSet;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ScheduleSetRepository;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.ScheduleSetService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
import java.util.Map;

/**
 * Controller REST para gestión de Conjuntos de Horarios.
 * Requiere rol OWNER o SUPERVISOR.
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/professionals/{professionalId}/schedule-sets")
@RequiredArgsConstructor
@Tag(name = "Owner - Schedule Sets", description = "Gestión de conjuntos de horarios de profesionales")
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerScheduleSetController {

    private final ScheduleSetService scheduleSetService;
    private final AccessControlService accessControlService;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;
    private final CompanyRepository companyRepository;
    private final ScheduleSetRepository scheduleSetRepository;
    private final ProfessionalProfileService professionalProfileService;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final TenantFilterManager tenantFilterManager;

    // ===== VALIDACIÓN DE ACCESO =====

    private UserAccount resolveCurrentUser() {
        return userAccountService.findById(securityUtils.getCurrentUserId());
    }

    private void validateCompanyAccess(Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));
        accessControlService.validateAnyRoleInCompany(
                resolveCurrentUser(), company, UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(companyId);
    }

    private void validateScheduleSetAccess(Long setId) {
        ScheduleSet scheduleSet = scheduleSetRepository.findById(setId)
                .orElseThrow(() -> new EntityNotFoundException("ScheduleSet", setId));
        accessControlService.validateAnyRoleInCompany(
                resolveCurrentUser(), scheduleSet.getCompany(), UserRole.OWNER, UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(scheduleSet.getCompany().getId());
    }

    private void validateProfessionalAccess(Long professionalId) {
        UserAccount user = resolveCurrentUser();
        ProfessionalProfile prof = professionalProfileService.findById(professionalId);
        List<ProfessionalCompanyAssignment> assignments =
                professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);
        boolean hasAccess = assignments.stream()
                .anyMatch(a -> accessControlService.hasAnyRoleInCompany(
                        user, a.getCompany(), UserRole.OWNER, UserRole.SUPERVISOR));
        if (!hasAccess) {
            throw new UnauthorizedException("No tienes acceso a los horarios de este profesional");
        }
    }

    // ===== LISTAR CONJUNTOS =====

    @GetMapping
    @Operation(
        summary = "Listar conjuntos de horarios",
        description = "Obtiene todos los conjuntos de horarios de un profesional en una empresa"
    )
    @ApiResponse(responseCode = "200", description = "Lista de conjuntos obtenida exitosamente")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    public ResponseEntity<List<ScheduleSetSummaryDTO>> getScheduleSets(
            @PathVariable Long professionalId,
            @RequestParam Long companyId) {
        
        log.info("GET /api/owner/professionals/{}/schedule-sets?companyId={}", professionalId, companyId);
        validateCompanyAccess(companyId);
        
        List<ScheduleSetSummaryDTO> scheduleSets = scheduleSetService
                .getScheduleSetsByProfessional(professionalId, companyId);
        
        return ResponseEntity.ok(scheduleSets);
    }

    // ===== OBTENER DETALLE =====

    @GetMapping("/{setId}")
    @Operation(
        summary = "Obtener detalle de conjunto",
        description = "Obtiene el detalle completo de un conjunto incluyendo todos sus bloques"
    )
    @ApiResponse(responseCode = "200", description = "Detalle obtenido exitosamente")
    @ApiResponse(responseCode = "404", description = "Conjunto no encontrado")
    public ResponseEntity<ScheduleSetDTO> getScheduleSetById(
            @PathVariable Long professionalId,
            @PathVariable Long setId) {
        
        log.info("GET /api/owner/professionals/{}/schedule-sets/{}", professionalId, setId);
        validateScheduleSetAccess(setId);
        
        ScheduleSetDTO scheduleSet = scheduleSetService.getScheduleSetById(setId);
        
        return ResponseEntity.ok(scheduleSet);
    }

    // ===== CREAR CONJUNTO =====

    @PostMapping
    @Operation(
        summary = "Crear conjunto de horarios",
        description = "Crea un nuevo conjunto de horarios y genera automáticamente los bloques"
    )
    @ApiResponse(responseCode = "201", description = "Conjunto creado exitosamente")
    @ApiResponse(responseCode = "400", description = "Datos inválidos o nombre duplicado")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    public ResponseEntity<ScheduleSetDTO> createScheduleSet(
            @PathVariable Long professionalId,
            @RequestParam Long companyId,
            @Valid @RequestBody ScheduleSetCreateRequestDTO request) {
        
        log.info("POST /api/owner/professionals/{}/schedule-sets - Creating '{}'", 
                 professionalId, request.getName());
        validateCompanyAccess(companyId);
        
        ScheduleSetDTO created = scheduleSetService
                .createScheduleSet(professionalId, companyId, request);
        
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    // ===== ACTUALIZAR CONJUNTO =====

    @PutMapping("/{setId}")
    @Operation(
        summary = "Actualizar conjunto de horarios",
        description = "Actualiza un conjunto existente. Los bloques se regeneran automáticamente."
    )
    @ApiResponse(responseCode = "200", description = "Conjunto actualizado exitosamente")
    @ApiResponse(responseCode = "404", description = "Conjunto no encontrado")
    @ApiResponse(responseCode = "400", description = "Datos inválidos")
    public ResponseEntity<ScheduleSetDTO> updateScheduleSet(
            @PathVariable Long professionalId,
            @PathVariable Long setId,
            @Valid @RequestBody ScheduleSetCreateRequestDTO request) {
        
        log.info("PUT /api/owner/professionals/{}/schedule-sets/{}", professionalId, setId);
        validateScheduleSetAccess(setId);
        
        ScheduleSetDTO updated = scheduleSetService.updateScheduleSet(setId, request);
        
        return ResponseEntity.ok(updated);
    }

    // ===== ELIMINAR CONJUNTO =====

    @DeleteMapping("/{setId}")
    @Operation(
        summary = "Eliminar conjunto de horarios",
        description = "Desactiva el conjunto y sus bloques (soft delete). No se eliminan físicamente."
    )
    @ApiResponse(responseCode = "204", description = "Conjunto eliminado exitosamente")
    @ApiResponse(responseCode = "404", description = "Conjunto no encontrado")
    public ResponseEntity<Void> deleteScheduleSet(
            @PathVariable Long professionalId,
            @PathVariable Long setId) {
        
        log.info("DELETE /api/owner/professionals/{}/schedule-sets/{}", professionalId, setId);
        validateScheduleSetAccess(setId);
        
        scheduleSetService.deleteScheduleSet(setId);
        
        return ResponseEntity.noContent().build();
    }

    // ===== ACTIVAR CONJUNTO =====

    @PatchMapping("/{setId}/activate")
    @Operation(
        summary = "Activar conjunto de horarios",
        description = "Activa el conjunto y todos sus bloques"
    )
    @ApiResponse(responseCode = "200", description = "Conjunto activado exitosamente")
    public ResponseEntity<Map<String, String>> activateScheduleSet(
            @PathVariable Long professionalId,
            @PathVariable Long setId) {
        
        log.info("PATCH /api/owner/professionals/{}/schedule-sets/{}/activate", professionalId, setId);
        validateScheduleSetAccess(setId);
        
        scheduleSetService.activateScheduleSet(setId);
        
        return ResponseEntity.ok(Map.of(
            "message", "Conjunto de horarios activado exitosamente",
            "scheduleSetId", setId.toString()
        ));
    }

    // ===== DESACTIVAR CONJUNTO =====

    @PatchMapping("/{setId}/deactivate")
    @Operation(
        summary = "Desactivar conjunto de horarios",
        description = "Desactiva el conjunto y todos sus bloques sin eliminarlos"
    )
    @ApiResponse(responseCode = "200", description = "Conjunto desactivado exitosamente")
    public ResponseEntity<Map<String, String>> deactivateScheduleSet(
            @PathVariable Long professionalId,
            @PathVariable Long setId) {
        
        log.info("PATCH /api/owner/professionals/{}/schedule-sets/{}/deactivate", professionalId, setId);
        validateScheduleSetAccess(setId);
        
        scheduleSetService.deactivateScheduleSet(setId);
        
        return ResponseEntity.ok(Map.of(
            "message", "Conjunto de horarios desactivado exitosamente",
            "scheduleSetId", setId.toString()
        ));
    }

    // ===== DUPLICAR CONJUNTO =====

    @PostMapping("/{setId}/duplicate")
    @Operation(
        summary = "Duplicar conjunto de horarios",
        description = "Crea una copia del conjunto con un nuevo nombre"
    )
    @ApiResponse(responseCode = "201", description = "Conjunto duplicado exitosamente")
    @ApiResponse(responseCode = "400", description = "Nombre duplicado")
    public ResponseEntity<ScheduleSetDTO> duplicateScheduleSet(
            @PathVariable Long professionalId,
            @PathVariable Long setId,
            @RequestBody Map<String, String> request) {
        
        String newName = request.get("newName");
        log.info("POST /api/owner/professionals/{}/schedule-sets/{}/duplicate - New name: '{}'", 
                 professionalId, setId, newName);
        validateScheduleSetAccess(setId);
        
        ScheduleSetDTO duplicated = scheduleSetService.duplicateScheduleSet(setId, newName);
        
        return ResponseEntity.status(HttpStatus.CREATED).body(duplicated);
    }

    // ===== VISTA PREVIA =====

    @PostMapping("/preview")
    @Operation(
        summary = "Vista previa de conjunto",
        description = "Genera una vista previa sin crear el conjunto, mostrando cuántos bloques se generarían"
    )
    @ApiResponse(responseCode = "200", description = "Vista previa generada exitosamente")
    public ResponseEntity<ScheduleSetPreviewDTO> previewScheduleSet(
            @PathVariable Long professionalId,
            @Valid @RequestBody ScheduleSetCreateRequestDTO request) {
        
        log.info("POST /api/owner/professionals/{}/schedule-sets/preview", professionalId);
        validateProfessionalAccess(professionalId);
        
        ScheduleSetPreviewDTO preview = scheduleSetService.previewScheduleSet(request);
        
        return ResponseEntity.ok(preview);
    }

    // ===== ELIMINACIÓN MASIVA =====

    @PostMapping("/bulk-delete")
    @Operation(
        summary = "Eliminar horarios por criterios",
        description = "Elimina múltiples bloques según criterios: rango de fechas, días de semana, horario específico, etc."
    )
    @ApiResponse(responseCode = "200", description = "Bloques eliminados exitosamente")
    public ResponseEntity<Map<String, Object>> bulkDeleteScheduleBlocks(
            @PathVariable Long professionalId,
            @Valid @RequestBody DeleteScheduleCriteriaDTO criteria) {
        
        log.info("POST /api/owner/professionals/{}/schedule-sets/bulk-delete", professionalId);
        validateProfessionalAccess(professionalId);
        
        int deletedCount = scheduleSetService.deleteScheduleBlocksByCriteria(criteria);
        
        return ResponseEntity.ok(Map.of(
            "deletedCount", deletedCount,
            "message", String.format("Se eliminaron %d bloques de horario", deletedCount)
        ));
    }
}

