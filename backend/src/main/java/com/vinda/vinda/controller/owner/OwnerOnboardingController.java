package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.onboarding.OnboardingStatusDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.OnboardingService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controller para el estado de onboarding del owner.
 * Expone un endpoint de solo lectura que computa en tiempo real
 * qué pasos de configuración inicial completó el negocio.
 *
 * @since MIS-001
 */
@RestController
@RequestMapping("/api/owner/companies/{companyId}/onboarding-status")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class OwnerOnboardingController {

    private final OnboardingService onboardingService;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    /**
     * Devuelve los flags de onboarding de la empresa.
     * Todos los checks filtran por companyId (multi-tenant).
     */
    @GetMapping
    public ResponseEntity<OnboardingStatusDTO> getOnboardingStatus(
            @PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(onboardingService.getStatus(company));
    }

    private Company resolveAndValidate(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        UserAccount user = userAccountService.findById(userId);
        List<Company> companies = userCompanyContextService.getCompaniesByRole(user, UserRole.OWNER);
        // Also check SUPERVISOR role
        if (companies.isEmpty()) {
            companies = userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR);
        }
        return companies.stream()
                .filter(c -> c.getId().equals(companyId))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException(
                        "No tenés permiso para ver el estado de onboarding de esta empresa"));
    }
}
