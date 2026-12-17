package com.vinda.vinda.controller;

import com.vinda.vinda.model.dto.strike.ClientStrikeResponseDTO;
import com.vinda.vinda.model.dto.strike.StrikePolicyResponseDTO;
import com.vinda.vinda.model.dto.strike.UpdateStrikePolicyRequestDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ClientStrike;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.mapper.StrikeMapper;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Controller para gestión de strikes y políticas.
 * Solo accesible por OWNER/SUPERVISOR.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Slf4j
@RestController
@RequestMapping("/api/strikes")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class StrikeController {

    private final StrikeService strikeService;
    private final StrikeMapper strikeMapper;
    private final ClientProfileService clientProfileService;
    private final SecurityUtils securityUtils;

    private Company resolveCompany() {
        return securityUtils.getCurrentOwnerCompany();
    }

    /**
     * Obtiene la política de strikes de la empresa.
     * GET /api/strikes/policy
     */
    @GetMapping("/policy")
    public ResponseEntity<StrikePolicyResponseDTO> getPolicy(Authentication authentication) {
        Company company = resolveCompany();

        StrikePolicy policy = strikeService.getOrCreatePolicy(company);
        return ResponseEntity.ok(strikeMapper.toDTO(policy));
    }

    /**
     * Actualiza la política de strikes.
     * PUT /api/strikes/policy
     */
    @PutMapping("/policy")
    public ResponseEntity<StrikePolicyResponseDTO> updatePolicy(
            @Valid @RequestBody UpdateStrikePolicyRequestDTO request,
            Authentication authentication) {
        
        log.debug("Updating strike policy");
        
        Company company = resolveCompany();

        StrikePolicy policy = strikeService.updatePolicy(
                company,
                request.getMaxStrikes(),
                request.getMinHoursBeforeCancel(),
                request.isAutoPendingApproval(),
                request.getResetStrikesAfterDays(),
                request.isUseBusinessDays(),
                request.getTimezone(),
                request.getMaxChangesBeforeStrike(),
                request.getAbsenceResponseHours() != null ? request.getAbsenceResponseHours() : 24,
                request.getMembershipCancellationCausesStrike()
        );

        return ResponseEntity.ok(strikeMapper.toDTO(policy));
    }

    /**
     * Lista clientes con strikes.
     * GET /api/strikes/clients
     */
    @GetMapping("/clients")
    public ResponseEntity<List<ClientStrikeResponseDTO>> getClientsWithStrikes(
            Authentication authentication) {
        
        Company company = resolveCompany();

        List<ClientStrike> strikes = strikeService.getClientsWithStrikes(company);
        List<ClientStrikeResponseDTO> dtos = strikes.stream()
                .map(strikeMapper::toDTO)
                .collect(Collectors.toList());

        return ResponseEntity.ok(dtos);
    }

    /**
     * Lista clientes que alcanzaron el límite de strikes.
     * GET /api/strikes/clients/at-limit
     */
    @GetMapping("/clients/at-limit")
    public ResponseEntity<List<ClientStrikeResponseDTO>> getClientsAtLimit(
            Authentication authentication) {
        
        Company company = resolveCompany();

        List<ClientStrike> strikes = strikeService.getClientsAtLimit(company);
        List<ClientStrikeResponseDTO> dtos = strikes.stream()
                .map(strikeMapper::toDTO)
                .collect(Collectors.toList());

        return ResponseEntity.ok(dtos);
    }

    /**
     * Resetea los strikes de un cliente.
     * POST /api/strikes/clients/{clientId}/reset
     */
    @PostMapping("/clients/{clientId}/reset")
    public ResponseEntity<Void> resetStrikes(
            @PathVariable Long clientId,
            @RequestParam(required = false) String reason,
            Authentication authentication) {
        
        log.debug("Resetting strikes for client {}", clientId);
        
        Company company = resolveCompany();

        ClientProfile client = clientProfileService.findById(clientId);
        strikeService.resetStrikes(client, company, reason != null ? reason : "Manual reset by owner");

        return ResponseEntity.noContent().build();
    }

    /**
     * Busca clientes con strikes por nombre.
     * GET /api/strikes/clients/search?name=...
     */
    @GetMapping("/clients/search")
    public ResponseEntity<List<ClientStrikeResponseDTO>> searchClients(
            @RequestParam String name,
            Authentication authentication) {
        
        Company company = resolveCompany();

        List<ClientStrike> strikes = strikeService.searchClientsByName(company, name);
        List<ClientStrikeResponseDTO> dtos = strikes.stream()
                .map(strikeMapper::toDTO)
                .collect(Collectors.toList());

        return ResponseEntity.ok(dtos);
    }

    /**
     * Obtiene el detalle de strikes de un cliente incluyendo historial de eventos.
     * GET /api/strikes/clients/{clientId}/detail
     */
    @GetMapping("/clients/{clientId}/detail")
    public ResponseEntity<ClientStrikeResponseDTO> getClientStrikeDetail(
            @PathVariable Long clientId,
            Authentication authentication) {

        Company company = resolveCompany();
        ClientProfile client = clientProfileService.findById(clientId);

        ClientStrike clientStrike = strikeService.getOrCreateClientStrike(client, company);
        ClientStrikeResponseDTO dto = strikeMapper.toDTO(clientStrike, true);

        return ResponseEntity.ok(dto);
    }

    /**
     * Anula un strike individual (lo desactiva y descuenta del total).
     * PATCH /api/strikes/events/{eventId}/annul
     */
    /**
     * Anula un strike individual (lo desactiva y descuenta del total).
     * PATCH /api/strikes/events/{eventId}/annul
     *
     * R-MT-01: se pasa companyId al service para validar que el StrikeEvent pertenece
     * a la empresa del caller antes de anular — previene IDOR cross-tenant (CWE-639).
     */
    @PatchMapping("/events/{eventId}/annul")
    public ResponseEntity<Void> annulStrikeEvent(
            @PathVariable Long eventId,
            @RequestBody(required = false) java.util.Map<String, String> body,
            Authentication authentication) {

        // R-MT-01: resolveCompany() validates auth + obtains caller's tenant.
        // companyId is forwarded to the service for strict tenant ownership check.
        Company company = resolveCompany();
        String reason = body != null ? body.get("reason") : "Anulado por el dueño";
        strikeService.annulStrikeEvent(eventId, reason, company.getId());

        return ResponseEntity.noContent().build();
    }
}

