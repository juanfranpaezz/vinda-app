package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.admin.ActionTokenRequestDTO;
import com.vinda.vinda.model.dto.admin.ActionTokenResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ActionTokenService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Step-up authentication endpoint for destructive admin operations. (ADMIN-07)
 *
 * Single-endpoint flow:
 *   POST /api/admin/action-token/request  → issue token (re-auth via password)
 *
 * Destructive endpoints self-verify via headers X-Action-Token-Id / X-Action-Token
 * by calling ActionTokenService.requireValidToken() internally. No separate /verify
 * endpoint is needed — it was dead code and removed (REVIEW-01, 2026-04-19).
 *
 * Class-level @PreAuthorize(IS_ADMIN): requires ADMINISTRATOR role. This is
 * defence-in-depth on top of SecurityConfig URL rule (.requestMatchers("/api/admin/**")
 * .hasRole(ADMINISTRATOR)). R-ADMIN-07.
 */
@RestController
@RequestMapping("/api/admin/action-token")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class ActionTokenController {

    private final ActionTokenService actionTokenService;
    private final SecurityUtils securityUtils;

    /**
     * Request a new step-up action token.
     *
     * Admin must provide their current password for re-authentication. On success,
     * returns tokenId + rawToken valid for 5 minutes. Rate-limited to 5 per 15 minutes
     * per admin to prevent password brute-force via this endpoint. R-STEP-UP.
     */
    @PostMapping("/request")
    public ResponseEntity<ActionTokenResponseDTO> requestToken(
            @Valid @RequestBody ActionTokenRequestDTO dto) {
        UserAccount admin = securityUtils.getCurrentUserAccount();
        return ResponseEntity.ok(actionTokenService.request(admin, dto));
    }
}
