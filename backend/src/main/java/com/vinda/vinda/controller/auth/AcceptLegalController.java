package com.vinda.vinda.controller.auth;

import com.vinda.vinda.filter.TosAcceptanceFilter;
import com.vinda.vinda.model.dto.auth.AcceptLegalRequestDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import com.vinda.vinda.utils.TimezoneUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Endpoint for authenticated users to accept (or re-accept) the current
 * Terms of Service and Privacy Policy versions.
 *
 * Invoked by the frontend LegalReacceptModal when:
 *   1. A legacy user logs in whose acceptedTosVersion/acceptedPrivacyVersion is null.
 *   2. The ToS or PP was updated and TosAcceptanceInterceptor returned 412.
 *
 * Ley 25.326 Art 5.2: all acceptance events are stored with a server-side timestamp
 * so VINDA can prove informed consent if audited by AAIP.
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Endpoints para autenticación y registro de usuarios")
public class AcceptLegalController {

    private final UserAccountService userAccountService;
    private final UserAccountRepository userAccountRepository;
    private final SecurityUtils securityUtils;

    /**
     * Records the user's acceptance of the current ToS and Privacy Policy versions.
     *
     * Authenticated endpoint — the 412 flow guarantees the user is already logged in
     * (their JWT is valid; only the legal acceptance is missing).
     *
     * @param dto tosVersion + privacyVersion from the frontend legal page constants
     * @return 200 OK with acceptance timestamps (for frontend cache invalidation)
     */
    @Operation(
            summary = "Aceptar Términos y Política de Privacidad",
            description = "Registra la aceptación explícita de los documentos legales vigentes. " +
                          "Requerido cuando TosAcceptanceInterceptor devuelve 412. " +
                          "Ley 25.326 Art 5.2."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Aceptación registrada"),
            @ApiResponse(responseCode = "400", description = "Versión inválida o faltante"),
            @ApiResponse(responseCode = "401", description = "No autenticado")
    })
    @PostMapping("/accept-legal")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, Object>> acceptLegal(
            @Valid @RequestBody AcceptLegalRequestDTO dto) {

        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "No autenticado"));
        }

        UserAccount userAccount;
        try {
            userAccount = userAccountService.findById(userId);
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            log.warn("[AcceptLegal] UserAccount not found for userId={}", userId);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Usuario no encontrado. Iniciá sesión nuevamente."));
        }

        // Ley 25.326 Art 5.2: server-side timestamp — never trust client-supplied dates
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        // SECURITY: ignore client-supplied version, always pin server-side. Prevents pre-accepting
        // future versions (R-phase MEDIUM-1 2026-04-24). Sending tosVersion=999 would bypass
        // re-acceptance gate for future ToS bumps if we stored dto.getTosVersion() verbatim.
        userAccount.setAcceptedTosVersion(TosAcceptanceFilter.CURRENT_TOS_VERSION);
        userAccount.setAcceptedTosAt(now);
        userAccount.setAcceptedPrivacyVersion(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION);
        userAccount.setAcceptedPrivacyAt(now);
        userAccountRepository.save(userAccount);

        log.info("[AcceptLegal] userId={} accepted ToS v{} + PP v{} at {}",
                userId, TosAcceptanceFilter.CURRENT_TOS_VERSION, TosAcceptanceFilter.CURRENT_PRIVACY_VERSION, now);

        return ResponseEntity.ok(Map.of(
                "accepted", true,
                "tosVersion", TosAcceptanceFilter.CURRENT_TOS_VERSION,
                "privacyVersion", TosAcceptanceFilter.CURRENT_PRIVACY_VERSION,
                "acceptedAt", now.toString()
        ));
    }
}
