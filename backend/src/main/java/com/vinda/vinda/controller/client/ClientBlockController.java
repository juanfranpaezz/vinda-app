package com.vinda.vinda.controller.client;

import com.vinda.vinda.model.dto.clientblock.ClientBlockResponseDTO;
import com.vinda.vinda.model.dto.clientblock.UnblockRequestDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.service.ClientBlockService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.vinda.vinda.config.SecurityRoles;

/**
 * Cliente: consultar si está bloqueado y enviar solicitud de desbloqueo (S-03).
 * GET  /api/client/companies/{companyId}/block-status
 * POST /api/client/companies/{companyId}/unblock-request
 */
@Slf4j
@RestController
@RequestMapping("/api/client/companies/{companyId}")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_CLIENT)
public class ClientBlockController {

    private final ClientBlockService clientBlockService;
    private final ClientProfileService clientProfileService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    private ClientProfile getCurrentClient() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("No authenticated user found");
        }
        return clientProfileService.findByUserAccount(userAccountService.findById(userId));
    }

    @GetMapping("/block-status")
    public ResponseEntity<ClientBlockResponseDTO> getBlockStatus(@PathVariable Long companyId) {
        ClientProfile client = getCurrentClient();
        ClientBlockResponseDTO block = clientBlockService.getBlockForClient(client.getId(), companyId);
        if (block == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(block);
    }

    @PostMapping("/unblock-request")
    public ResponseEntity<Void> requestUnblock(
            @PathVariable Long companyId,
            @Valid @RequestBody(required = false) UnblockRequestDTO dto) {
        ClientProfile client = getCurrentClient();
        clientBlockService.requestUnblock(client, companyId, dto != null ? dto : new UnblockRequestDTO());
        return ResponseEntity.accepted().build();
    }
}
