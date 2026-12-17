package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.owner.AIUsageDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AnthropicCostTracker;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Endpoint admin del dueño para ver el consumo mensual de IA Anthropic.
 *
 * Implementa Q5=B (CEO 2026-05-11): el dueño ve cuánto IA consumió en el mes actual,
 * cuánto le falta para el tope y cuándo se renueva el contador. Si el cap está alcanzado
 * (blocked=true), el frontend muestra una alerta clara.
 *
 * Auth: OWNER only. Sin path param companyId — la empresa se resuelve del JWT (mismo
 * patrón que OwnerBillingController para evitar IDOR). Un dueño solo puede ver el
 * consumo de SU empresa.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/ai-usage")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerAIUsageController {

    private final UserAccountService userAccountService;
    private final UserCompanyContextService userCompanyContextService;
    private final SecurityUtils securityUtils;
    private final AnthropicCostTracker anthropicCostTracker;

    /**
     * Devuelve el consumo IA actual de la empresa autenticada.
     *
     * @return AIUsageDTO con costUsd, capUsd, percentUsed, periodStart, daysRemaining, blocked.
     */
    @GetMapping
    public ResponseEntity<AIUsageDTO> getUsage() {
        Company company = resolveOwnerCompany();
        log.info("Owner company {} requesting AI usage", company.getId());
        AIUsageDTO usage = anthropicCostTracker.getUsageForCompany(company.getId());
        return ResponseEntity.ok(usage);
    }

    /**
     * Resolves the Company of the authenticated JWT user (OWNER or SUPERVISOR).
     *
     * Q-O3=C (2026-05-22): SUPERVISOR tiene los mismos accesos que OWNER para consulta de AI usage.
     * Busca OWNER primero; si no tiene ese rol, busca SUPERVISOR.
     * Mismo patrón anti-IDOR que OwnerBillingController.resolveOwnerCompany().
     */
    private Company resolveOwnerCompany() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("No authenticated user found");
        }
        UserAccount user = userAccountService.findById(userId);
        List<Company> companies = userCompanyContextService.getCompaniesByRole(user, UserRole.OWNER);
        if (companies.isEmpty()) {
            // Q-O3=C: fallback a SUPERVISOR si no tiene OWNER
            companies = userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR);
        }
        if (companies.isEmpty()) {
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                    "No se encontró empresa para el usuario autenticado");
        }
        return companies.get(0);
    }
}
