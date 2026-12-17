package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.discount.DiscountCodeCreateRequestDTO;
import com.vinda.vinda.model.dto.discount.DiscountCodeResponseDTO;
import com.vinda.vinda.model.dto.discount.DiscountUsageResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ActionTokenService;
import com.vinda.vinda.service.DiscountCodeService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Admin CRUD for discount codes.
 *
 * All endpoints require ADMINISTRATOR role — owners cannot manage codes (R-ADMIN-ONLY).
 * Codes are platform-wide (no companyId), so no tenant context needed here.
 *
 * Endpoint summary:
 *   POST   /api/admin/discount-codes              — create
 *   GET    /api/admin/discount-codes              — list paginated
 *   PATCH  /api/admin/discount-codes/{id}/toggle  — toggle active
 *   DELETE /api/admin/discount-codes/{id}         — soft-delete
 *   GET    /api/admin/discount-codes/{id}/usages  — list usages for a code
 */
@RestController
@RequestMapping("/api/admin/discount-codes")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class AdminDiscountController {

    private final DiscountCodeService discountCodeService;
    private final SecurityUtils securityUtils;
    // FIX-4 (GAP-03 2026-04-24): step-up auth on DELETE — irreversible soft-delete requires
    // re-authentication to match the established pattern for destructive admin actions. R-STEP-UP.
    private final ActionTokenService actionTokenService;

    @PostMapping
    public ResponseEntity<DiscountCodeResponseDTO> create(
            @Valid @RequestBody DiscountCodeCreateRequestDTO request) {
        UserAccount admin = securityUtils.getCurrentUserAccount();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(discountCodeService.create(request, admin));
    }

    @GetMapping
    public ResponseEntity<Page<DiscountCodeResponseDTO>> list(
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(discountCodeService.listAll(pageable));
    }

    /**
     * FIX-2 (GAP-02 2026-04-24): passes admin + ipAddress to service for audit log.
     * Toggle is reversible, so no step-up required (per CEO default GAP-03 decision). R-AUDIT.
     */
    @PatchMapping("/{id}/toggle")
    public ResponseEntity<DiscountCodeResponseDTO> toggle(
            @PathVariable Long id, HttpServletRequest httpRequest) {
        UserAccount admin = securityUtils.getCurrentUserAccount();
        return ResponseEntity.ok(discountCodeService.toggleActive(id, admin, getClientIp(httpRequest)));
    }

    /**
     * FIX-2 (GAP-02 2026-04-24): passes admin + ipAddress to service for audit log.
     * FIX-4 (GAP-03 2026-04-24): DELETE is irreversible — requires step-up ActionToken
     * matching the pattern established by AdminUserController.toggleActive and unlockAccount.
     * StepUpRequiredException (HTTP 403 STEP_UP_REQUIRED) prompts the StepUpPrompt modal. R-STEP-UP.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id, HttpServletRequest httpRequest) {
        UserAccount admin = securityUtils.getCurrentUserAccount();
        // Step-up: discount code delete is irreversible (soft-delete sets active=false permanently
        // from the user's perspective). Consistent with the project pattern for destructive admin
        // actions. Toggle (reversible) does NOT require step-up. R-STEP-UP.
        Long tokenId = parseTokenId(httpRequest.getHeader("X-Action-Token-Id"));
        String rawToken = httpRequest.getHeader("X-Action-Token");
        actionTokenService.requireValidToken(admin, tokenId, rawToken, "DELETE_DISCOUNT_CODE");
        discountCodeService.delete(id, admin, getClientIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/usages")
    public ResponseEntity<Page<DiscountUsageResponseDTO>> listUsages(
            @PathVariable Long id,
            @PageableDefault(size = 20, sort = "usedAt") Pageable pageable) {
        return ResponseEntity.ok(discountCodeService.listUsages(id, pageable));
    }

    /**
     * Extract real client IP — mirrors AdminUserController.getClientIp().
     * Priority: CF-Connecting-IP > X-Real-IP > RemoteAddr.
     */
    private String getClientIp(HttpServletRequest request) {
        String cf = request.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) return cf;
        String xReal = request.getHeader("X-Real-IP");
        if (xReal != null && !xReal.isBlank()) return xReal;
        return request.getRemoteAddr();
    }

    /**
     * Parse X-Action-Token-Id header safely. Null on absent/non-numeric input so
     * requireValidToken() throws STEP_UP_REQUIRED (not a confusing 500). R-STEP-UP.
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
