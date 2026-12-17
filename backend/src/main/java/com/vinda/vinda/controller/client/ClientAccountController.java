package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.user.AccountDeactivateDTO;
import com.vinda.vinda.model.dto.user.AccountEmailChangeDTO;
import com.vinda.vinda.model.dto.user.AccountPasswordChangeDTO;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * PO §30 — Gestión de cuenta (contraseña, email, baja lógica).
 *
 * R2-AUTH-01 fix: @PreAuthorize added at class level for declarative enforcement,
 * consistent with post-security-audit pattern across all controllers.
 */
@RestController
@RequestMapping("/api/client/account")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class ClientAccountController {

    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody AccountPasswordChangeDTO dto) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(401).build();
        }
        userAccountService.changePassword(userId, dto.getCurrentPassword(), dto.getNewPassword());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/email")
    public ResponseEntity<Void> changeEmail(@Valid @RequestBody AccountEmailChangeDTO dto) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(401).build();
        }
        userAccountService.changeEmail(userId, dto.getCurrentPassword(), dto.getNewEmail());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/deactivate")
    public ResponseEntity<Void> deactivate(@Valid @RequestBody AccountDeactivateDTO dto) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(401).build();
        }
        userAccountService.deactivateAccount(userId, dto.getCurrentPassword());
        return ResponseEntity.noContent().build();
    }
}
