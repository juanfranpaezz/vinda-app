package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.loyalty.LoyaltyCardResponseDTO;
import com.vinda.vinda.model.dto.loyalty.LoyaltyProgramRequestDTO;
import com.vinda.vinda.model.dto.loyalty.LoyaltyProgramResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.LoyaltyService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/owner/loyalty")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerLoyaltyController {

    private final LoyaltyService loyaltyService;
    private final SecurityUtils securityUtils;

    /** Obtener el programa de fidelidad actual de la empresa. */
    @GetMapping("/program")
    public ResponseEntity<LoyaltyProgramResponseDTO> getProgram(Authentication auth) {
        Company company = resolveCompany(auth);
        return loyaltyService.getProgramByCompany(company.getId())
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    /** Crear o actualizar el programa de fidelidad. */
    @PostMapping("/program")
    public ResponseEntity<LoyaltyProgramResponseDTO> upsertProgram(
            @Valid @RequestBody LoyaltyProgramRequestDTO request,
            Authentication auth) {
        Company company = resolveCompany(auth);
        LoyaltyProgramResponseDTO result = loyaltyService.upsertProgram(company, request);
        log.info("Loyalty program upserted by owner for company {}", company.getId());
        return ResponseEntity.ok(result);
    }

    /** Listar todas las tarjetas de clientes de esta empresa. */
    @GetMapping("/cards")
    public ResponseEntity<List<LoyaltyCardResponseDTO>> getCards(Authentication auth) {
        Company company = resolveCompany(auth);
        return ResponseEntity.ok(loyaltyService.getCardsByCompany(company.getId()));
    }

    /** Canjear una tarjeta completada. */
    @PostMapping("/cards/{cardId}/redeem")
    public ResponseEntity<LoyaltyCardResponseDTO> redeemCard(
            @PathVariable Long cardId,
            Authentication auth) {
        Company company = resolveCompany(auth);
        LoyaltyCardResponseDTO result = loyaltyService.redeemCard(cardId, company.getId());
        log.info("Loyalty card {} redeemed by owner for company {}", cardId, company.getId());
        return ResponseEntity.ok(result);
    }

    private Company resolveCompany(Authentication auth) {
        return securityUtils.getCurrentOwnerCompany();
    }
}
