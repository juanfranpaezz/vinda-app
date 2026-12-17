package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.clientblock.ClientBlockResponseDTO;
import com.vinda.vinda.model.dto.clientblock.CreateClientBlockRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ClientBlockService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.AccessControlService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Owner: listar, crear y eliminar bloqueos de clientes (S-03).
 * GET /api/owner/companies/{companyId}/client-blocks
 * POST /api/owner/companies/{companyId}/client-blocks
 * DELETE /api/owner/companies/{companyId}/client-blocks/{blockId}
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies/{companyId}/client-blocks")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class OwnerClientBlockController {

    private final ClientBlockService clientBlockService;
    private final CompanyService companyService;
    private final UserAccountService userAccountService;
    private final AccessControlService accessControlService;

    @GetMapping
    public ResponseEntity<List<ClientBlockResponseDTO>> list(
            @PathVariable Long companyId,
            Authentication authentication) {
        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);
        List<ClientBlockResponseDTO> list = clientBlockService.listByCompany(owner, companyId);
        return ResponseEntity.ok(list);
    }

    @PostMapping
    public ResponseEntity<ClientBlockResponseDTO> block(
            @PathVariable Long companyId,
            @Valid @RequestBody CreateClientBlockRequestDTO dto,
            Authentication authentication) {
        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);
        ClientBlockResponseDTO created = clientBlockService.block(owner, companyId, dto);
        return ResponseEntity.ok(created);
    }

    @DeleteMapping("/{blockId}")
    public ResponseEntity<Void> unblock(
            @PathVariable Long companyId,
            @PathVariable Long blockId,
            Authentication authentication) {
        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);
        clientBlockService.unblock(owner, companyId, blockId);
        return ResponseEntity.noContent().build();
    }
}
