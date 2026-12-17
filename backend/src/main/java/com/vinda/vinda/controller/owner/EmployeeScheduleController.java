package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.EmployeeScheduleService;
import com.vinda.vinda.service.UserAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;

/**
 * Endpoints para gestión de empleados "solo horarios" (horarios internos).
 * Accesible por OWNER y SUPERVISOR de la empresa.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/employee-schedules")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
// Todos los endpoints reciben @PathVariable Long companyId (assignments, employees, toggle).
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class EmployeeScheduleController {

    private final EmployeeScheduleService employeeScheduleService;
    private final UserAccountService userAccountService;
    private final AccessControlService accessControlService;
    private final CompanyRepository companyRepository;

    /**
     * GET /api/owner/employee-schedules/{companyId}/assignments
     * Devuelve todos los profesionales de la empresa con su flag scheduleOnly.
     */
    @GetMapping("/{companyId}/assignments")
    public ResponseEntity<List<Map<String, Object>>> getAssignments(
            @PathVariable Long companyId, Authentication auth) {
        validateOwnerAccess(companyId, auth);
        return ResponseEntity.ok(employeeScheduleService.getAssignmentsWithScheduleFlag(companyId));
    }

    /**
     * GET /api/owner/employee-schedules/{companyId}/employees
     * Devuelve solo los empleados "solo horarios" con sus schedule sets.
     */
    @GetMapping("/{companyId}/employees")
    public ResponseEntity<List<Map<String, Object>>> getScheduleOnlyEmployees(
            @PathVariable Long companyId, Authentication auth) {
        validateOwnerAccess(companyId, auth);
        return ResponseEntity.ok(employeeScheduleService.getScheduleOnlyEmployees(companyId));
    }

    /**
     * PUT /api/owner/employee-schedules/{companyId}/toggle/{professionalId}
     * Marca/desmarca un profesional como "solo horarios".
     */
    @PutMapping("/{companyId}/toggle/{professionalId}")
    public ResponseEntity<?> toggleScheduleOnly(
            @PathVariable Long companyId,
            @PathVariable Long professionalId,
            @Valid @RequestBody Map<String, Boolean> body,
            Authentication auth) {
        validateOwnerAccess(companyId, auth);
        boolean scheduleOnly = Boolean.TRUE.equals(body.get("scheduleOnly"));
        try {
            employeeScheduleService.setScheduleOnly(professionalId, companyId, scheduleOnly);
            return ResponseEntity.ok(Map.of("professionalId", professionalId, "scheduleOnly", scheduleOnly));
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    private void validateOwnerAccess(Long companyId, Authentication auth) {
        UserAccount user = userAccountService.findByEmail(auth.getName());
        var company = companyRepository.findById(companyId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Company", companyId));
        if (!accessControlService.hasAnyRoleInCompany(user, company, UserRole.OWNER, UserRole.SUPERVISOR)) {
            throw new UnauthorizedException("No tienes permiso para gestionar empleados de esta empresa");
        }
    }
}
