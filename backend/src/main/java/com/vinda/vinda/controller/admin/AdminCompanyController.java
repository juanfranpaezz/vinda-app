package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.admin.*;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ActionTokenService;
import com.vinda.vinda.service.AdminService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/companies")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class AdminCompanyController {

    private final AdminService adminService;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;
    private final ActionTokenService actionTokenService;

    @GetMapping
    public ResponseEntity<Page<AdminCompanyListItemDTO>> getCompanies(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String plan,
            @RequestParam(required = false) String status,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(adminService.getCompanies(search, plan, status, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminCompanyDetailDTO> getCompanyDetail(@PathVariable Long id) {
        return ResponseEntity.ok(adminService.getCompanyDetail(id));
    }

    @PutMapping("/{id}/plan")
    public ResponseEntity<AdminCompanyDetailDTO> changePlan(
            @PathVariable Long id,
            @Valid @RequestBody AdminChangePlanRequestDTO request,
            HttpServletRequest httpRequest) {
        UserAccount admin = resolveAdmin();
        return ResponseEntity.ok(adminService.changePlan(id, request, admin, getClientIp(httpRequest)));
    }

    /**
     * ADMIN-07: suspendCompany is destructive (cancels all future appointments for the tenant).
     * Requires a valid, unconsumed ActionToken passed via headers X-Action-Token-Id and X-Action-Token.
     *
     * Flow: admin calls POST /api/admin/action-token/request (re-auth with password) →
     * receives tokenId + rawToken → sends them here as headers → requireValidToken() verifies
     * and consumes the token → suspension proceeds. StepUpRequiredException (HTTP 403,
     * code=STEP_UP_REQUIRED) triggers the StepUpPrompt modal in the frontend. R-STEP-UP.
     */
    @PutMapping("/{id}/suspend")
    public ResponseEntity<AdminCompanyDetailDTO> suspendCompany(
            @PathVariable Long id,
            @RequestBody AdminSuspendCompanyRequestDTO request,
            HttpServletRequest httpRequest) {
        UserAccount admin = resolveAdmin();
        // Step-up check: destructive action — requires a valid ActionToken issued for "SUSPEND_COMPANY".
        // Headers are optional in the sense that Spring doesn't enforce them — but requireValidToken()
        // throws StepUpRequiredException if absent, which maps to 403 STEP_UP_REQUIRED. R-STEP-UP.
        Long tokenId = parseTokenId(httpRequest.getHeader("X-Action-Token-Id"));
        String rawToken = httpRequest.getHeader("X-Action-Token");
        actionTokenService.requireValidToken(admin, tokenId, rawToken, "SUSPEND_COMPANY");
        return ResponseEntity.ok(adminService.suspendCompany(id, request, admin, getClientIp(httpRequest)));
    }

    @PutMapping("/{id}/reactivate")
    public ResponseEntity<AdminCompanyDetailDTO> reactivateCompany(
            @PathVariable Long id,
            HttpServletRequest httpRequest) {
        UserAccount admin = resolveAdmin();
        return ResponseEntity.ok(adminService.reactivateCompany(id, admin, getClientIp(httpRequest)));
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
     * Parse X-Action-Token-Id header safely. Returns null (instead of throwing) when the header
     * is absent or non-numeric — requireValidToken() treats null as "no token → step-up needed".
     * Throwing NumberFormatException here would produce a confusing 500 instead of STEP_UP_REQUIRED.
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
