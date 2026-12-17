package com.vinda.vinda.controller.professional;

import com.vinda.vinda.config.GoogleOAuthConfig;
import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.gcal.GoogleCalendarStatusDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.GoogleCalendarService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.Map;

/**
 * Controller for Google Calendar OAuth2 integration.
 *
 * Endpoints (all under /api/gcal, all require authentication):
 *   GET  /connect    → redirects professional to Google consent screen
 *   GET  /callback   → handles OAuth2 code from Google (called by Google, not the user directly)
 *   DELETE /disconnect → revokes token and removes GCal integration
 *   GET  /status     → returns connection status for the authenticated professional
 *
 * Security: requires PROFESSIONAL or OWNER role. Each endpoint validates that the
 * authenticated user can only manage their own professional's calendar.
 *
 * Multi-tenant: companyId is a required query param so the token is correctly
 * scoped to the company context (a professional may belong to multiple companies).
 */
@Slf4j
@RestController
@RequestMapping("/api/gcal")
@RequiredArgsConstructor
@Tag(name = "Google Calendar", description = "OAuth2 integration for professional calendar sync")
public class GoogleCalendarController {

    private final GoogleCalendarService googleCalendarService;
    private final SecurityUtils securityUtils;
    private final ProfessionalProfileRepository professionalProfileRepository;
    // Read-only config bean: used by /available to expose whether OAuth creds are configured
    private final GoogleOAuthConfig googleOAuthConfig;

    /**
     * Public availability check — tells the frontend whether Google OAuth2 creds are configured.
     * Returns { "available": true } only when client-id is not the sentinel "TBD" value.
     *
     * This endpoint is intentionally public (no @PreAuthorize) — it exposes no user data,
     * only server-side config state. Security: none needed (boolean flag, no PII).
     *
     * R-41: used by the frontend to hide the "Conectar Google Calendar" button when
     * OAuth credentials have not been loaded (GOOGLE_CLIENT_ID / GOOGLE_CLIENT_SECRET env vars).
     * When the vars are eventually set in prod, the button reappears automatically.
     */
    @GetMapping("/available")
    @Operation(summary = "Check whether Google OAuth2 credentials are configured (public)")
    public ResponseEntity<Map<String, Boolean>> available() {
        // "TBD" is the sentinel default set in application.properties when the env var is absent.
        // Treat empty string as unconfigured too — defensive against partial env injection.
        String id = googleOAuthConfig.getClientId();
        boolean configured = id != null && !id.isBlank() && !"TBD".equals(id);
        return ResponseEntity.ok(Map.of("available", configured));
    }

    /**
     * Initiates the Google OAuth2 flow.
     * Returns the consent URL so the frontend can redirect the user.
     *
     * Response: 200 with { "authUrl": "https://accounts.google.com/o/oauth2/v2/auth?..." }
     * The frontend must redirect the user to this URL (not handled server-side
     * because we are stateless and the frontend manages navigation).
     *
     * Returns 400 if the authenticated user has no ProfessionalProfile (B-04 fix: owner
     * without professional profile hit IllegalStateException → 500 before this fix).
     */
    @GetMapping("/connect")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_OR_OWNER_FOR_COMPANY)
    @Operation(summary = "Get Google Calendar OAuth2 consent URL")
    public ResponseEntity<Map<String, String>> connect(@RequestParam Long companyId) {
        Long professionalId = resolveCurrentProfessionalId();
        if (professionalId == null) {
            // B-04: owner without a professional profile hits this path. Return 400 instead of 500.
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Esta función está disponible solo para profesionales"));
        }
        String authUrl = googleCalendarService.getAuthUrl(professionalId, companyId);
        log.debug("GCal connect requested for professional={} company={}", professionalId, companyId);
        return ResponseEntity.ok(Map.of("authUrl", authUrl));
    }

    /**
     * OAuth2 callback endpoint called by Google after user grants/denies consent.
     *
     * Google redirects to: /api/gcal/callback?code=XXX&state={uuid}:professionalId:companyId
     *
     * On success: redirects to frontend /settings/integrations?gcal=success
     * On error: redirects to frontend /settings/integrations?gcal=error
     *
     * The state parameter encodes a CSRF nonce UUID + professionalId + companyId.
     * The UUID is generated at /connect time, stored in a short-TTL cache (5min), and
     * validated here before processing the code (F-01 fix: CSRF protection).
     *
     * This endpoint is intentionally PUBLIC (no @PreAuthorize) because Google calls it
     * as a redirect, not with a JWT. Security is provided by the CSRF nonce in state.
     */
    @GetMapping("/callback")
    @Operation(summary = "Google OAuth2 callback — handles authorization code from Google")
    public ResponseEntity<Void> callback(
            @RequestParam String code,
            @RequestParam String state) {

        try {
            // State format: "{uuid}:professionalId:companyId" — set during getAuthUrl() with CSRF nonce.
            // F-02: log only the non-sensitive first segment (UUID), never the raw state value
            // (logging raw state exposed professionalId:companyId to log readers — info disclosure).
            String[] parts = state.split(":");
            if (parts.length != 3) {
                // Redact state value: log only length to avoid leaking IDs in logs (F-02)
                log.warn("GCal callback received invalid state format (length={})", state.length());
                return ResponseEntity.status(302)
                        .location(URI.create("/settings/integrations?gcal=error&reason=invalid_state"))
                        .build();
            }

            String nonce = parts[0];
            Long professionalId = Long.parseLong(parts[1]);
            Long companyId = Long.parseLong(parts[2]);

            // F-01: verify CSRF nonce before exchanging the authorization code.
            // validateAndConsumeNonce() is single-use: removes the nonce from cache on match.
            // Rejects if nonce is absent, expired (>5min), or already consumed.
            if (!googleCalendarService.validateAndConsumeNonce(nonce)) {
                // Log nonce prefix only (first 8 chars of UUID) — not the full state (F-02)
                log.warn("GCal callback rejected: CSRF nonce invalid or expired (prefix={})",
                        nonce.length() >= 8 ? nonce.substring(0, 8) + "***" : "***");
                return ResponseEntity.status(302)
                        .location(URI.create("/settings/integrations?gcal=error&reason=csrf_invalid"))
                        .build();
            }

            googleCalendarService.handleCallback(code, professionalId, companyId);

            log.info("GCal connected successfully for professional={} company={}", professionalId, companyId);
            return ResponseEntity.status(302)
                    .location(URI.create("/settings/integrations?gcal=success"))
                    .build();

        } catch (Exception e) {
            log.error("GCal callback error: {}", e.getMessage(), e);
            return ResponseEntity.status(302)
                    .location(URI.create("/settings/integrations?gcal=error"))
                    .build();
        }
    }

    /**
     * Disconnects Google Calendar integration for the authenticated professional.
     * Revokes the OAuth2 token with Google and deletes it from the database.
     *
     * Idempotent: calling disconnect when not connected returns 200 with no error.
     * Returns 400 if the authenticated user has no ProfessionalProfile (B-04).
     */
    @DeleteMapping("/disconnect")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_OR_OWNER_FOR_COMPANY)
    @Operation(summary = "Disconnect Google Calendar integration")
    public ResponseEntity<Map<String, String>> disconnect(@RequestParam Long companyId) {
        Long professionalId = resolveCurrentProfessionalId();
        if (professionalId == null) {
            // B-04: owner without a professional profile — return 400 instead of 500.
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Esta función está disponible solo para profesionales"));
        }
        googleCalendarService.disconnect(professionalId, companyId);
        log.info("GCal disconnected for professional={} company={}", professionalId, companyId);
        return ResponseEntity.ok(Map.of("message", "Google Calendar desconectado correctamente"));
    }

    /**
     * Returns the current GCal connection status for the authenticated professional.
     * Used by the frontend to render the connect/disconnect button.
     * Returns 400 if the authenticated user has no ProfessionalProfile (B-04).
     */
    @GetMapping("/status")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_OR_OWNER_FOR_COMPANY)
    @Operation(summary = "Get Google Calendar connection status")
    public ResponseEntity<GoogleCalendarStatusDTO> getStatus(@RequestParam Long companyId) {
        Long professionalId = resolveCurrentProfessionalId();
        if (professionalId == null) {
            // B-04: owner without a professional profile — return 400 instead of 500.
            return ResponseEntity.badRequest().build();
        }
        GoogleCalendarStatusDTO status = googleCalendarService.getStatus(professionalId, companyId);
        return ResponseEntity.ok(status);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Resolves the professional profile ID for the current user.
     *
     * OWNER users may act as their own professional profile (if ownerIsProfessional).
     * This looks up by UserAccount.id via the professional profile repo.
     *
     * Returns null if the current user has no ProfessionalProfile (B-04 fix 2026-05-26:
     * previously threw IllegalStateException → 500. Callers now guard null → 400).
     * Null case = owner without a professional profile (valid user, wrong endpoint for them).
     */
    private Long resolveCurrentProfessionalId() {
        Long userId = securityUtils.getCurrentUserId();
        return professionalProfileRepository.findByUserAccountId(userId)
                .map(ProfessionalProfile::getId)
                .orElse(null);
    }
}
