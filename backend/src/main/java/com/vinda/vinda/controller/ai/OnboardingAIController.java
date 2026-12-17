package com.vinda.vinda.controller.ai;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.ai.OnboardingChatRequestDTO;
import com.vinda.vinda.model.dto.ai.OnboardingChatResponseDTO;
import com.vinda.vinda.model.dto.onboarding.OnboardingStatusDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.OnboardingAIService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for the VINDA AI Business Autopilot (Onboarding AI).
 *
 * Endpoints:
 * - POST /api/ai/onboarding-chat   — main Claude chat endpoint (OWNER JWT required)
 * - GET  /api/ai/onboarding-status — current onboarding step completion (OWNER JWT required)
 *
 * This is a SEPARATE controller from AIChatController.
 * The booking AI (/api/ai/chat) is public + HMAC-secured.
 * This controller is private + JWT-secured (OWNER role only).
 *
 * Multi-tenant safety: companyId from request body is validated against
 * the authenticated user's company via SecurityUtils.getCurrentOwnerCompany().
 *
 * @since 2026-04-14 (Kaszek × Anthropic Hackathon — AI Business Autopilot)
 */
@Slf4j
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class OnboardingAIController {

    private final OnboardingAIService onboardingAIService;
    private final SecurityUtils securityUtils;

    /**
     * Main onboarding chat endpoint.
     * Accepts an owner message and returns Claude's response with tool_use results.
     *
     * POST /api/ai/onboarding-chat
     * Authorization: Bearer {jwt}
     * Body: { companyId, sessionId (optional), message }
     *
     * Multi-tenant: companyId in body MUST match the authenticated owner's company.
     */
    @PostMapping("/onboarding-chat")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #request.companyId del body (Decisión CEO H#7).
    // El IDOR guard validateCompanyMatch se mantiene como defense-in-depth.
    @PreAuthorize("@accountRoleChecker.hasCompanyRoleFor(authentication, '" + SecurityRoles.OWNER + "', #request.companyId)")
    public ResponseEntity<OnboardingChatResponseDTO> onboardingChat(
            @Valid @RequestBody OnboardingChatRequestDTO request) {

        log.info("[OnboardingAI] chat request — companyId={} msgLen={}",
                request.getCompanyId(),
                request.getMessage() != null ? request.getMessage().length() : 0);

        // Multi-tenant validation: ensure authenticated owner owns this company
        Company company = securityUtils.getCurrentOwnerCompany();
        validateCompanyMatch(company, request.getCompanyId());

        OnboardingChatResponseDTO response = onboardingAIService.chat(company, request.getMessage());
        return ResponseEntity.ok(response);
    }

    /**
     * Returns the current onboarding completion status.
     * Used by the frontend to populate the preview panel on page load.
     *
     * GET /api/ai/onboarding-status?companyId={id}
     * Authorization: Bearer {jwt}
     */
    @GetMapping("/onboarding-status")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    public ResponseEntity<OnboardingStatusDTO> getOnboardingStatus(@RequestParam Long companyId) {
        log.info("[OnboardingAI] status request — companyId={}", companyId);

        Company company = securityUtils.getCurrentOwnerCompany();
        validateCompanyMatch(company, companyId);

        OnboardingStatusDTO status = onboardingAIService.getStatus(company);
        return ResponseEntity.ok(status);
    }

    /**
     * Validates that the companyId in the request body matches the authenticated owner's company.
     * Prevents an OWNER of company A from calling the autopilot on behalf of company B.
     */
    private void validateCompanyMatch(Company authenticatedCompany, Long requestedCompanyId) {
        if (!authenticatedCompany.getId().equals(requestedCompanyId)) {
            log.warn("[OnboardingAI] Company mismatch — authCompany={} requestedCompany={}",
                    authenticatedCompany.getId(), requestedCompanyId);
            throw new AccessDeniedException(
                    "No tenés permiso para configurar esta empresa. Solo podés configurar tu propia empresa.");
        }
    }
}
