package com.vinda.vinda.controller.auth;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.auth.InvitationVerifyResponseDTO;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterRequestDTO;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterResponseDTO;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import com.vinda.vinda.service.UnifiedRegisterService;
import com.vinda.vinda.util.PiiMaskUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

/**
 * Unified registration endpoint (2026-04-25).
 *
 * Single entry point that replaces caller-side switching between
 * /api/auth/register-owner and /api/auth/consumer-register. The legacy endpoints
 * remain functional (backward-compat for already-deployed clients) but new
 * frontends should call /api/auth/register-unified.
 *
 * Path note: existing /api/auth/register is the legacy endpoint that delegates a
 * single UserRegistrationStrategy choosing ClientProfile vs ProfessionalProfile by
 * RegisterDTO.role. Kept intact to avoid breaking any caller. New unified endpoint
 * uses /register-unified suffix.
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Registro unificado OWNER + CONSUMER con intent")
public class UnifiedRegisterController {

    private final UnifiedRegisterService unifiedRegisterService;
    private final BusinessMetricsService businessMetricsService;

    @Operation(
            summary = "Registro unificado (OWNER o CONSUMER)",
            description = "Endpoint único que captura intent (OWNER vs CLIENT) + plan opcional. " +
                    "Reemplaza /register-owner y /consumer-register. " +
                    "OWNER → email verification. CONSUMER+phone → OTP. CONSUMER sin phone → email."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Usuario registrado — siguiente paso en nextStep"),
            @ApiResponse(responseCode = "400", description = "Validación falló (intent inválido, plan+CLIENT, phone formato)"),
            @ApiResponse(responseCode = "409", description = "Email ya registrado")
    })
    @PostMapping("/register-unified")
    public ResponseEntity<UnifiedRegisterResponseDTO> register(
            @Valid @RequestBody UnifiedRegisterRequestDTO dto) {
        log.info("[UnifiedRegister] POST /register-unified email={} intendedRole={} intendedPlan={}",
                PiiMaskUtil.maskEmail(dto.getEmail()),
                dto.getIntendedRole(),
                dto.getIntendedPlan());

        try {
            UnifiedRegisterResponseDTO response = unifiedRegisterService.register(dto);

            // Business metric: separate counter for OWNER vs CLIENT funnels so the
            // analytics dashboard can show conversion-to-checkout (OWNER) vs
            // conversion-to-first-booking (CLIENT) without parsing every request.
            // Refactor 2026-04-27: response.intendedRole ahora es String (no enum).
            String roleLabel = response.getIntendedRole() != null && !response.getIntendedRole().isBlank()
                    ? response.getIntendedRole()
                    : "UNKNOWN";
            businessMetricsService.recordUserRegistration(roleLabel);

            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (InvalidEntityException e) {
            log.warn("[UnifiedRegister] Validation failed: {}", e.getMessage());
            // W1-M-04 (2026-05-08 audit): always return 400 — never 409 — to prevent user
            // enumeration via different HTTP status codes (attacker learns which emails exist).
            // Use nextStep="ALREADY_EXISTS" in body so frontend can show "tenés cuenta?" CTA
            // without relying on status 409. Generic message hides which condition triggered it.
            boolean isDuplicate = e.getMessage() != null && e.getMessage().contains("already exists");
            String nextStep = isDuplicate ? "ALREADY_EXISTS" : "ERROR";
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    UnifiedRegisterResponseDTO.builder()
                            .email(dto.getEmail())
                            .nextStep(nextStep)
                            .build()
            );
        } catch (Exception e) {
            log.error("[UnifiedRegister] Unexpected error", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    UnifiedRegisterResponseDTO.builder()
                            .email(dto.getEmail())
                            .nextStep("ERROR")
                            .build()
            );
        }
    }

    /**
     * Verify invitation token (Caso B link directo, 2026-05-16).
     *
     * Endpoint público — el invitado todavía NO tiene cuenta. Se llama desde el frontend
     * al cargar /register cuando viene el query param ?invitationToken=X.
     *
     * Devuelve:
     * - 200 OK + InvitationVerifyResponseDTO si el token es válido (inviteeEmail, companyName, role).
     *   El frontend pre-llena el campo email y lo bloquea, muestra banner "Te invitaron a {companyName}".
     * - 410 Gone con body genérico {"error":"Invitación inválida o expirada","code":"INVITATION_INVALID"}
     *   para CUALQUIER razón de rechazo (no existe, usado, expirado, revocado, company inactiva).
     *
     * Frente 5 (enumeration mitigation): respuesta uniforme para todos los rechazos. Un atacante
     *   que prueba UUIDs aleatorios NO puede distinguir "no existe" vs "ya usado" etc.
     * Frente 11 (rate limit): este endpoint comparte el bucket "search" (100/min prod) — definido
     *   en RateLimitFilter como fallthrough. Sin esto, brute force de UUIDs sería trivial.
     *   TODO post-MVP: agregar bucket dedicado más estricto (5/min) para este path específico.
     *
     * NO consume el token (no marca tokenUsedAt). El consume real ocurre en register() cuando
     * el user envía el form completo.
     */
    @Operation(
            summary = "Verificar token de invitación (Caso B link directo)",
            description = "Valida el invitationToken del email y devuelve el email + empresa + rol " +
                    "que el frontend usa para pre-llenar y bloquear el form de register."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Token válido — invitee + empresa + rol"),
            @ApiResponse(responseCode = "410", description = "Token inválido, usado, expirado o revocado " +
                    "(respuesta genérica, no distingue motivo — frente 5 enumeration mitigation)")
    })
    @GetMapping("/invitation-verify")
    public ResponseEntity<?> verifyInvitationToken(@RequestParam("token") String token) {
        // Logging deliberadamente lacónico — frente 9 (token leak): NO loguear el token completo.
        // Si hace falta debug, agregar PiiMaskUtil para mostrar primeros 8 chars.
        log.info("[UnifiedRegister] GET /invitation-verify (token-prefix-only)");

        try {
            Optional<InvitationVerifyResponseDTO> result =
                    unifiedRegisterService.verifyInvitationToken(token);

            if (result.isPresent()) {
                return ResponseEntity.ok(result.get());
            }

            // 410 Gone con mensaje genérico — frente 5 enumeration
            return ResponseEntity.status(HttpStatus.GONE).body(
                    Map.of(
                            "error", "Invitación inválida o expirada",
                            "code", "INVITATION_INVALID"
                    )
            );
        } catch (Exception e) {
            // Defensive: nunca filtrar stack trace al cliente.
            log.error("[UnifiedRegister] Unexpected error verifying invitation token", e);
            return ResponseEntity.status(HttpStatus.GONE).body(
                    Map.of(
                            "error", "Invitación inválida o expirada",
                            "code", "INVITATION_INVALID"
                    )
            );
        }
    }
}
