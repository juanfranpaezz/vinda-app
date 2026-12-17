package com.vinda.vinda.controller.consumer;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.consumer.ConsumerLinkDTO;
import com.vinda.vinda.model.dto.consumer.UpdatePermissionsDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.consumer.ConsumerLinkService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controlador para endpoints consumer-facing de CompanyConsumerLink (C.1.a, C.1.b, C.2.a, C.2.b).
 *
 * D-SEC-2 (post-refactor 2026-04-27 C-phase CR-1): el rol "CLIENT" desapareció. Cualquier USER
 * autenticado es potencial consumer; el control real es la verificación de ownership del link
 * via @consumerSecurity.isOwnLink (CWE-639 IDOR). Constante {@link SecurityRoles#IS_CLIENT}
 * apunta a IS_AUTHENTICATED post-refactor (ver SecurityRoles.java:55).
 */
@RestController
@RequestMapping("/api/consumer/links")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class ConsumerLinksController {

    private final ConsumerLinkService consumerLinkService;
    private final SecurityUtils securityUtils;

    @GetMapping
    // C-phase CR-1 (2026-04-27): hasRole('CLIENT') literal devolvía 403 silencioso post-refactor
    // (ROLE_CLIENT no existe en authorities — solo ROLE_USER/ROLE_ADMIN). Migrado a IS_CLIENT
    // (= IS_AUTHENTICATED) preservando semántica "consumer puede ver sus propios links".
    @PreAuthorize(SecurityRoles.IS_CLIENT)
    public ResponseEntity<List<ConsumerLinkDTO>> getConsumerLinks() {
        UserAccount user = securityUtils.getCurrentUserAccount();
        List<ConsumerLinkDTO> links = consumerLinkService.getConsumerLinks(user);
        return ResponseEntity.ok(links);
    }

    @GetMapping("/{linkId}")
    // C-phase CR-1 (2026-04-27): ver nota arriba — IS_CLIENT + isOwnLink preserva ownership check.
    @PreAuthorize(SecurityRoles.IS_CLIENT + " and @consumerSecurity.isOwnLink(#linkId, authentication)")
    public ResponseEntity<ConsumerLinkDTO> getConsumerLink(@PathVariable Long linkId) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        ConsumerLinkDTO link = consumerLinkService.getConsumerLink(linkId, user);
        return ResponseEntity.ok(link);
    }

    @PutMapping("/{linkId}/permissions")
    // C-phase CR-1 (2026-04-27): ver nota arriba.
    @PreAuthorize(SecurityRoles.IS_CLIENT + " and @consumerSecurity.isOwnLink(#linkId, authentication)")
    public ResponseEntity<ConsumerLinkDTO> updatePermissions(
            @PathVariable Long linkId,
            @Valid @RequestBody UpdatePermissionsDTO dto) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        ConsumerLinkDTO updated = consumerLinkService.updatePermissions(linkId, dto, user);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{linkId}")
    // C-phase CR-1 (2026-04-27): ver nota arriba.
    @PreAuthorize(SecurityRoles.IS_CLIENT + " and @consumerSecurity.isOwnLink(#linkId, authentication)")
    public ResponseEntity<Void> revokeLink(@PathVariable Long linkId) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        consumerLinkService.revokeLink(linkId, user);
        return ResponseEntity.noContent().build();
    }
}
