package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.admin.AdminUserDetailDTO;
import com.vinda.vinda.model.dto.admin.AdminUserListItemDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ActionTokenService;
import com.vinda.vinda.service.AdminAuditLogService;
import com.vinda.vinda.service.AdminService;
import com.vinda.vinda.service.LoginAttemptService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class AdminUserController {

    private final AdminService adminService;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;
    private final LoginAttemptService loginAttemptService;
    private final AdminAuditLogService adminAuditLogService;
    private final ActionTokenService actionTokenService;

    @GetMapping
    public ResponseEntity<Page<AdminUserListItemDTO>> getUsers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(adminService.getUsers(search, role, status, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminUserDetailDTO> getUserDetail(@PathVariable Long id) {
        return ResponseEntity.ok(adminService.getUserDetail(id));
    }

    @PutMapping("/{id}/verify-email")
    public ResponseEntity<AdminUserDetailDTO> verifyEmail(
            @PathVariable Long id,
            HttpServletRequest httpRequest) {
        UserAccount admin = resolveAdmin();
        return ResponseEntity.ok(adminService.verifyEmail(id, admin, getClientIp(httpRequest)));
    }

    /**
     * ADMIN-07: toggleActive is destructive — deactivating a user blocks their access.
     * Requires a valid ActionToken via X-Action-Token-Id / X-Action-Token headers.
     * StepUpRequiredException (HTTP 403 STEP_UP_REQUIRED) prompts the StepUpPrompt modal. R-STEP-UP.
     */
    @PutMapping("/{id}/toggle-active")
    public ResponseEntity<AdminUserDetailDTO> toggleActive(
            @PathVariable Long id,
            HttpServletRequest httpRequest) {
        UserAccount admin = resolveAdmin();
        // Step-up check: account deactivation is irreversible from the user's perspective.
        Long tokenId = parseTokenId(httpRequest.getHeader("X-Action-Token-Id"));
        String rawToken = httpRequest.getHeader("X-Action-Token");
        actionTokenService.requireValidToken(admin, tokenId, rawToken, "TOGGLE_USER_ACTIVE");
        return ResponseEntity.ok(adminService.toggleActive(id, admin, getClientIp(httpRequest)));
    }

    @PostMapping("/{id}/send-password-reset")
    public ResponseEntity<Void> sendPasswordReset(
            @PathVariable Long id,
            HttpServletRequest httpRequest) {
        UserAccount admin = resolveAdmin();
        adminService.sendPasswordReset(id, admin, getClientIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    /**
     * PENTEST-03 fix: unlock a user account locked by too many failed login attempts.
     *
     * Without this endpoint, an attacker could maintain perpetual lockout of any owner account by
     * sending 5 wrong-password requests every 14 minutes (just before the 15-min auto-expiry resets).
     * Only ADMINISTRATOR can unlock (enforced by class-level @PreAuthorize); action is audit-logged
     * for accountability. R-PENTEST-03.
     *
     * ADMIN-07: unlock requires step-up auth — a stolen JWT could otherwise unlock a targeted account
     * and immediately attempt brute-force against it. R-STEP-UP.
     *
     * @param email  the account email to unlock (case-insensitive; path variable)
     */
    @PostMapping("/{email}/unlock")
    public ResponseEntity<Void> unlockAccount(
            @PathVariable String email,
            HttpServletRequest httpRequest) {
        UserAccount admin = resolveAdmin();
        // Step-up check: unlocking a blocked account is security-sensitive — it removes a
        // brute-force protection barrier. Require explicit re-authentication. R-STEP-UP.
        Long tokenId = parseTokenId(httpRequest.getHeader("X-Action-Token-Id"));
        String rawToken = httpRequest.getHeader("X-Action-Token");
        actionTokenService.requireValidToken(admin, tokenId, rawToken, "UNLOCK_ACCOUNT");
        // Clear the Caffeine in-memory failed-attempt counter for this email
        loginAttemptService.clearFailures(email);
        // ADMIN-01: logWithDetails serializes via ObjectMapper — prevents JSON injection via crafted
        // email values (PENTEST-03-A: raw string concat allowed email-shaped payloads to corrupt log).
        adminAuditLogService.logWithDetails(admin, "UNLOCK_ACCOUNT", "USER", null,
                Map.of("unlockedEmail", email), getClientIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    private UserAccount resolveAdmin() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("No autenticado");
        return userAccountService.findById(userId);
    }

    private String getClientIp(HttpServletRequest request) {
        String cf = request.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) return cf;
        String xReal = request.getHeader("X-Real-IP");
        if (xReal != null && !xReal.isBlank()) return xReal;
        return request.getRemoteAddr();
    }

    /**
     * Parse X-Action-Token-Id header safely. Returns null on absent/non-numeric header so
     * requireValidToken() can throw STEP_UP_REQUIRED (not a confusing 500). R-STEP-UP.
     */
    private Long parseTokenId(String header) {
        if (header == null || header.isBlank()) return null;
        try {
            return Long.parseLong(header.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
