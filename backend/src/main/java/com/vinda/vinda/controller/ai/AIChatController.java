package com.vinda.vinda.controller.ai;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.ai.*;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AIChatService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.VindaAIService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

/**
 * REST controller for the VINDA AI Receptionist.
 * Public endpoints scoped by companyId; stats endpoint requires authentication.
 *
 * Endpoints:
 * - GET  /api/ai/company-info/{companyId}         — company info for AI (public)
 * - GET  /api/ai/services/{companyId}              — list active services (public)
 * - GET  /api/ai/available-slots/{companyId}       — available slots (public)
 * - POST /api/ai/create-appointment               — book a slot (public)
 * - GET  /api/ai/appointment-stats/{companyId}    — owner stats (OWNER/SUPERVISOR only)
 * - POST /api/ai/chat                             — main Claude chat endpoint (public)
 *
 * @since 2026-04-10 (Kaszek × Anthropic Hackathon)
 */
@Slf4j
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AIChatController {

    private final AIChatService aiChatService;
    private final VindaAIService vindaAIService;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;
    private final UserCompanyContextService userCompanyContextService;

    /**
     * Returns company info for the AI receptionist.
     * Includes name, description, phone, branches and services.
     *
     * GET /api/ai/company-info/{companyId}
     */
    @GetMapping("/company-info/{companyId}")
    public ResponseEntity<AICompanyInfoDTO> getCompanyInfo(@PathVariable Long companyId) {
        log.info("AI: getCompanyInfo companyId={}", companyId);
        AICompanyInfoDTO info = aiChatService.getCompanyInfo(companyId);
        if (info == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(info);
    }

    /**
     * Returns active services for the company.
     *
     * GET /api/ai/services/{companyId}
     */
    @GetMapping("/services/{companyId}")
    public ResponseEntity<List<AIServiceDTO>> getServices(@PathVariable Long companyId) {
        log.info("AI: getServices companyId={}", companyId);
        return ResponseEntity.ok(aiChatService.getServices(companyId));
    }

    /**
     * Returns available appointment slots for the company.
     * Optionally filtered by serviceId and/or date range.
     * If no date specified, returns next 7 days.
     *
     * GET /api/ai/available-slots/{companyId}?serviceId=X&date=YYYY-MM-DD
     * GET /api/ai/available-slots/{companyId}?serviceId=X&startDate=YYYY-MM-DD&endDate=YYYY-MM-DD
     */
    @GetMapping("/available-slots/{companyId}")
    public ResponseEntity<List<AIAvailableSlotDTO>> getAvailableSlots(
            @PathVariable Long companyId,
            @RequestParam(required = false) Long serviceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {

        log.info("AI: getAvailableSlots companyId={}, serviceId={}, date={}", companyId, serviceId, date);

        // Accept single ?date= as shorthand for a specific day
        LocalDate effectiveStart = date != null ? date : startDate;
        LocalDate effectiveEnd = date != null ? date : endDate;

        return ResponseEntity.ok(aiChatService.getAvailableSlots(companyId, serviceId, effectiveStart, effectiveEnd));
    }

    /**
     * Creates a real appointment for a walk-in client.
     * If the client doesn't exist, creates a new walk-in profile.
     *
     * POST /api/ai/create-appointment
     * Body: { companyId, appointmentId, clientName, clientEmail, clientPhone }
     */
    @PostMapping("/create-appointment")
    public ResponseEntity<AIAppointmentConfirmationDTO> createAppointment(
            @RequestParam Long companyId,
            @Valid @RequestBody AICreateAppointmentRequestDTO request) {
        log.info("AI: createAppointment companyId={}, appointmentId={}, client={}",
                companyId, request.getAppointmentId(), request.getClientName());
        AIAppointmentConfirmationDTO confirmation = aiChatService.createAppointment(companyId, request, null);
        return ResponseEntity.ok(confirmation);
    }

    /**
     * Returns basic appointment stats for owner analytics via natural language.
     * SECURED: requires OWNER or SUPERVISOR role and must belong to the requested company.
     *
     * GET /api/ai/appointment-stats/{companyId}?period=month
     */
    @GetMapping("/appointment-stats/{companyId}")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
    // validateStatsAccess() abajo se mantiene como defense-in-depth (post C-phase eliminó bypass ADMIN).
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    public ResponseEntity<AIStatsDTO> getStats(
            @PathVariable Long companyId,
            @RequestParam(required = false, defaultValue = "month") String period) {
        log.info("AI: getStats companyId={}, period={}", companyId, period);
        validateStatsAccess(companyId);
        return ResponseEntity.ok(aiChatService.getStats(companyId, period));
    }

    /**
     * Validates that the authenticated user belongs to the requested companyId.
     * Prevents an OWNER of company A from reading stats of company B.
     *
     * D2-cont-2 Bloque 2 (2026-04-28): bypass ADMIN ELIMINADO per Decisión CEO H#3
     * (ADMIN y USER disjuntos). ADMIN sin UserRoleAssignment OWNER/SUPERVISOR en
     * la company NO puede ver stats — debe ir por endpoint admin dedicado (futuro
     * /api/admin/ai/stats/{companyId}). Esto cierra la inconsistencia detectada
     * en C-phase: SecurityUtils ya no bypasaba pero este método sí.
     */
    private void validateStatsAccess(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new AccessDeniedException("Usuario no autenticado");
        }
        UserAccount user = userAccountService.findById(userId);
        List<Company> ownerCompanies = userCompanyContextService.getCompaniesByRole(user, UserRole.OWNER);
        List<Company> supervisorCompanies = userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR);
        boolean hasAccess = Stream.concat(ownerCompanies.stream(), supervisorCompanies.stream())
                .anyMatch(c -> c.getId().equals(companyId));
        if (!hasAccess) {
            throw new AccessDeniedException("No tenés permiso para ver estadísticas de esta empresa");
        }
    }

    /**
     * Explicit GET handler for /api/ai/chat — returns 405 Method Not Allowed.
     *
     * Without this, Spring MVC has no registered handler for GET /api/ai/chat and may
     * propagate to the error pipeline, resulting in a 500 instead of 405. Declaring
     * the method explicitly forces Spring to emit a clean 405 with an Allow: POST header.
     * A-02 security finding: prevents 500 leaking internal stack traces to crawlers.
     */
    @GetMapping("/chat")
    public ResponseEntity<Void> chatGetNotAllowed() {
        // GET is not supported; POST /api/ai/chat is the valid method
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).build();
    }

    /**
     * Main Claude-powered chat endpoint.
     * Accepts a user message and returns Claude's response with optional tool_use.
     *
     * POST /api/ai/chat
     * Body: { companyId, sessionId (optional), message }
     */
    @PostMapping("/chat")
    public ResponseEntity<AIChatResponseDTO> chat(@Valid @RequestBody AIChatRequestDTO request) {
        log.info("AI: chat companyId={}, session={}, message length={}",
                request.getCompanyId(), request.getSessionId(),
                request.getMessage() != null ? request.getMessage().length() : 0);

        AIChatResponseDTO response = vindaAIService.chat(
                request.getCompanyId(),
                request.getSessionId(),
                request.getMessage());

        return ResponseEntity.ok(response);
    }
}
