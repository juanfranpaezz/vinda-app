package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.team.TeamMemberDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.OwnerProfessionalManagementService;
import com.vinda.vinda.service.UserAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controlador REST para auto-inscripción del dueño como profesional de su empresa.
 *
 * Base URL: /api/owner/companies/{companyId}
 *
 * Endpoints:
 * - POST /{companyId}/self-enroll-professional: el dueño se auto-inscribe como
 *   profesional de su propia empresa con un clic (Q4=B, sin formulario).
 *
 * Separado de OwnerController para mantener cohesión por dominio. OwnerController
 * ya maneja ~6 endpoints de invitaciones + appointments; agregar aquí evita que ese
 * controller crezca sin límite (SRP + anti-fat-controller).
 *
 * NOTA: Renombrado a OwnerSelfEnrollController (era OwnerProfessionalManagementController)
 * para evitar ConflictingBeanDefinitionException con el controller preexistente en
 * controller/owner/ que gestiona horarios de profesionales. Spring Boot usa el nombre de
 * clase simple como bean name por defecto — dos clases con el mismo nombre en packages
 * distintos generan conflicto fatal al arrancar el contexto. Fix aplicado en R-phase.
 *
 * Todos los endpoints requieren rol OWNER. La variante _FOR_COMPANY valida además
 * que el OWNER sea específicamente dueño del companyId en el path (H#7 defense-in-depth).
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies")
@RequiredArgsConstructor
// Q-O3=C: IS_OWNER_OR_SUPERVISOR genérico en la clase — caller tiene OWNER o SUPERVISOR en alguna empresa.
// Cada endpoint usa IS_OWNER_OR_SUPERVISOR_FOR_COMPANY para scope estricto por companyId concreto.
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerSelfEnrollController {

    private final OwnerProfessionalManagementService ownerProfessionalManagementService;
    private final CompanyService companyService;
    private final UserAccountService userAccountService;
    private final AccessControlService accessControlService;

    /**
     * Auto-inscripción del dueño como profesional de su propia empresa.
     *
     * El dueño ya existe en el sistema con rol OWNER. Este endpoint crea su perfil
     * profesional y lo habilita a aparecer en el selector de profesionales para que
     * los clientes puedan reservar turnos con él directamente.
     *
     * No requiere formulario (Q4=B). Nombre y foto se auto-completan desde UserAccount.
     *
     * @param companyId     ID de la empresa (path param).
     * @param authentication JWT del dueño autenticado.
     * @return 201 Created con TeamMemberDTO del nuevo profesional.
     *         400 Bad Request si el dueño ya tiene rol PROFESSIONAL activo en la empresa.
     *         403 Forbidden si el JWT no corresponde al owner de esa company.
     *         404 Not Found si la empresa no existe.
     */
    // H#7 + Q-O3=C: IS_OWNER_OR_SUPERVISOR_FOR_COMPANY valida que el caller sea OWNER o SUPERVISOR
    // de ESTA empresa específica (SpEL binding #companyId). Defense-in-depth + SUPERVISOR=OWNER.
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    @PostMapping("/{companyId}/self-enroll-professional")
    public ResponseEntity<TeamMemberDTO> selfEnrollAsProfessional(
            @PathVariable Long companyId,
            Authentication authentication
    ) {
        log.info("Owner self-enroll request for company {}", companyId);

        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);

        // Segunda capa de validación de ownership (misma que OwnerController para consistencia).
        // Aunque @PreAuthorize IS_OWNER_FOR_COMPANY ya valida el JWT, el servicio accessControl
        // verifica la UserRoleAssignment persistida en DB — cubre el edge case de un token
        // emitido antes de que el rol haya sido revocado en DB pero todavía válido en JWT.
        // Q-O3=C: SUPERVISOR puede auto-inscribirse como profesional en su empresa
        accessControlService.validateAnyRoleInCompany(owner, company, com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);

        TeamMemberDTO result = ownerProfessionalManagementService
                .selfEnrollAsProfessional(owner, company);

        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }
}
