package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.consumer.BusinessConsumerLinkDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.consumer.ConsumerLinkService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Controlador para endpoints business-facing de CompanyConsumerLink (C.1.c, C.1.d).
 *
 * D-SEC-1: Endpoints solo devuelven consumers con consent activo.
 * BusinessConsumerLinkDTO strips cross-tenant fields (phone masked, no permission details).
 *
 * Pattern: usa SecurityUtils.getCurrentOwnerCompany() para obtener la empresa del owner
 * autenticado y habilitar el tenant filter.
 */
@RestController
@RequestMapping("/api/owner/companies/{companyId}/consumer-links")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class OwnerConsumerLinksController {

    private final ConsumerLinkService consumerLinkService;
    private final SecurityUtils securityUtils;

    /**
     * C.1.c: GET /api/owner/companies/{companyId}/consumer-links
     * Lista consumers con links activos de una empresa (D-SEC-1 stripped).
     *
     * Solo devuelve consumers con ConsentRecord activo.
     *
     * @param companyId ID de la empresa
     * @param pageable paginación
     * @return página de consumers con consent activo (BusinessConsumerLinkDTO stripped)
     */
    @GetMapping
    // C-phase CR-1 (2026-04-27): hasRole('OWNER')/hasRole('SUPERVISOR') literal devolvía 403 silencioso
    // post-refactor (esos roles ya no son authorities Spring; viven en JwtUserDetails.companies).
    // Migrado a IS_OWNER_OR_SUPERVISOR (SpEL custom @accountRoleChecker.hasAnyCompanyRole). El IDOR
    // guard contra companyId del path se mantiene abajo (líneas 56-58).
    // D2-cont-2 Bloque 1 (2026-04-28): scoped por #companyId del path (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    public ResponseEntity<Page<BusinessConsumerLinkDTO>> getBusinessConsumerLinks(
            @PathVariable Long companyId,
            Pageable pageable) {
        // getCurrentOwnerCompany ya valida que el user tiene acceso a companyId
        Company company = securityUtils.getCurrentOwnerCompany();

        // BP-08 2026-04-20: IDOR guard — throw 403 (not 400) when companyId path param doesn't
        // match the authenticated owner's company. 400 leaks that the companyId was recognized;
        // 403 is the semantically correct response for a cross-tenant access attempt (CWE-284).
        if (!company.getId().equals(companyId)) {
            throw new AccessDeniedException("No tenés permiso para acceder a esta empresa");
        }

        Page<BusinessConsumerLinkDTO> links = consumerLinkService.getBusinessConsumerLinks(company, pageable);
        return ResponseEntity.ok(links);
    }

    /**
     * C.1.d: GET /api/owner/companies/{companyId}/consumer-links/{linkId}
     * Obtiene detalle de un consumer link desde la vista del business (D-SEC-1).
     *
     * Verifica que link.company.id == companyId (IDOR check).
     * Solo devuelve si hay ConsentRecord activo.
     *
     * @param companyId ID de la empresa
     * @param linkId ID del link
     * @return detalle stripped del consumer
     */
    @GetMapping("/{linkId}")
    // C-phase CR-1 (2026-04-27): ver nota arriba.
    // D2-cont-2 Bloque 1 (2026-04-28): scoped por #companyId del path (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    public ResponseEntity<BusinessConsumerLinkDTO> getBusinessConsumerLink(
            @PathVariable Long companyId,
            @PathVariable Long linkId) {
        Company company = securityUtils.getCurrentOwnerCompany();

        // BP-08 2026-04-20: Same IDOR guard as list endpoint — 403 for cross-tenant access attempt.
        if (!company.getId().equals(companyId)) {
            throw new AccessDeniedException("No tenés permiso para acceder a esta empresa");
        }

        BusinessConsumerLinkDTO link = consumerLinkService.getBusinessConsumerLink(linkId, company);
        return ResponseEntity.ok(link);
    }
}
