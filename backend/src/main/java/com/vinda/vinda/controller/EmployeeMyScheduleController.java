package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.EmployeeScheduleService;
import com.vinda.vinda.service.UserAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Endpoint para que un empleado "solo horarios" vea su propia grilla de trabajo.
 */
@RestController
@RequestMapping("/api/employee")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_PROFESSIONAL)
public class EmployeeMyScheduleController {

    private final EmployeeScheduleService employeeScheduleService;
    private final UserAccountService userAccountService;
    private final ProfessionalProfileRepository professionalProfileRepository;

    /**
     * GET /api/employee/my-schedule?companyId={id}
     * Devuelve los schedule sets y bloques del profesional autenticado en una empresa.
     */
    @GetMapping("/my-schedule")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_FOR_COMPANY)
    public ResponseEntity<List<Map<String, Object>>> getMySchedule(
            @RequestParam Long companyId, Authentication auth) {
        UserAccount user = userAccountService.findByEmail(auth.getName());
        ProfessionalProfile prof = professionalProfileRepository.findByUserAccount(user)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "No se encontró perfil profesional para este usuario"));
        return ResponseEntity.ok(employeeScheduleService.getMySchedule(prof.getId(), companyId));
    }
}
