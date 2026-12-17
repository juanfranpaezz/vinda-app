package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.plan.PlanLimitsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.PlanLimitService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Endpoints para consultar el plan de suscripción y los límites actuales de una empresa.
 *
 * Solo accesible por el OWNER de la empresa.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies")
@RequiredArgsConstructor
@Tag(name = "Owner - Plan de Suscripción", description = "Endpoints para consultar el plan activo y uso actual")
@SecurityRequirement(name = "Bearer Authentication")
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
// Todos los endpoints reciben @PathVariable Long companyId.
@PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
public class PlanController {

    private final PlanLimitService planLimitService;
    private final CompanyService companyService;
    private final UserAccountService userAccountService;
    private final AccessControlService accessControlService;
    private final SecurityUtils securityUtils;

    /**
     * Retorna el plan de suscripción activo y el uso actual vs límites del plan.
     *
     * @param companyId ID de la empresa
     * @return PlanLimitsDTO con plan, límites y uso actual
     */
    @GetMapping("/{companyId}/plan")
    @Operation(
        summary = "Consultar plan activo y uso",
        description = "Retorna el plan de suscripción actual de la empresa junto con el uso de profesionales "
            + "y turnos mensuales contra los límites del plan. Solo accesible por el OWNER."
    )
    public ResponseEntity<PlanLimitsDTO> getPlanLimits(@PathVariable Long companyId) {
        Long currentUserId = securityUtils.getCurrentUserId();
        log.debug("User {} querying plan limits for company {}", currentUserId, companyId);

        UserAccount userAccount = userAccountService.findById(currentUserId);
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(userAccount, company, UserRole.OWNER);

        PlanLimitsDTO dto = planLimitService.getPlanLimits(company);
        return ResponseEntity.ok(dto);
    }
}
