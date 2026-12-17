package com.vinda.vinda.controller.owner;

import com.vinda.vinda.model.dto.onboarding.WizardSubmitRequestDTO;
import com.vinda.vinda.model.dto.onboarding.WizardSubmitResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.BusinessOnboardingService;
import com.vinda.vinda.utils.SecurityUtils;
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

/**
 * Endpoint protegido del wizard de onboarding de negocios.
 *
 * <p><b>Refactor 2026-05-06 (flujo único de registro):</b> el endpoint pasó de
 * {@code POST /api/public/business-onboarding/wizard} (público) a
 * {@code POST /api/owner/business-onboarding/wizard} (JWT requerido).
 * Razón: unificar el flujo de auth — el único registro público es {@code /api/auth/register};
 * el wizard se invoca desde el panel del usuario logueado vía CTA "Crear mi empresa".
 *
 * <p><b>Contrato API (frontend consumer: {@code businessOnboardingAPI.js}):</b>
 * <pre>
 * POST /api/owner/business-onboarding/wizard    (JWT required)
 *   201 — Negocio creado
 *   400 — Validación falló (campos requeridos, plan upgrade bypass, price tampering)
 *   401 — Sin JWT (Spring Security)
 *   409 — El usuario ya tiene OWNER role activo (BRK-004 V1.0, Q6=A)
 *   412 — Email del usuario no verificado (Q5=A)
 *   500 — Error interno
 * </pre>
 *
 * <p>Tier-preview público sigue en {@code /api/public/business-onboarding/tier-preview}
 * (separado en {@link com.vinda.vinda.controller.publicapi.BusinessOnboardingTierPreviewController}).
 *
 * <p>Rate limit: comparte el {@code registrationBucket} (30/h prod por IP) — protege
 * contra DoS aunque el endpoint requiera JWT (un atacante con muchos JWT válidos podría
 * crear muchas companies/Hour). R-2 fix continúa aplicando con el path nuevo.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/business-onboarding")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Business Onboarding (Owner)", description = "Wizard de alta de negocio — usuario logueado")
public class OwnerBusinessOnboardingController {

    private final BusinessOnboardingService businessOnboardingService;
    private final SecurityUtils securityUtils;

    @Operation(
            summary = "Registrar negocio vía wizard (usuario logueado)",
            description = "Crea Company + UserRoleAssignment(OWNER) atómicamente. " +
                    "Pre-requisitos: email del usuario verificado (412 si no), " +
                    "usuario sin OWNER role activo (409 si ya tiene empresa)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Negocio creado — trialEndsAt a 30 días"),
            @ApiResponse(responseCode = "400", description = "Validación falló (campos, plan bypass, price tamper)"),
            @ApiResponse(responseCode = "401", description = "Sin JWT — Spring Security rechaza antes de entrar al controller"),
            @ApiResponse(responseCode = "409", description = "Usuario ya tiene una empresa (BRK-004 V1.0)"),
            @ApiResponse(responseCode = "412", description = "Email no verificado — debe verificar antes de crear empresa"),
            @ApiResponse(responseCode = "500", description = "Error interno — el frontend muestra opción de retry")
    })
    @PostMapping("/wizard")
    public ResponseEntity<WizardSubmitResponseDTO> submitWizard(
            @Valid @RequestBody WizardSubmitRequestDTO request) {

        // Refactor 2026-05-06: identidad del owner viene del JWT, no del body.
        // SecurityUtils.getCurrentUserAccount() lanza IllegalStateException si no hay user
        // (caso imposible bajo @PreAuthorize("isAuthenticated()") pero defense-in-depth).
        UserAccount currentUser = securityUtils.getCurrentUserAccount();

        log.info("[OwnerBizOnboarding] POST /wizard userId={} plan={} cycle={}",
                currentUser.getId(),
                request.getSelectedPlan(),
                request.getBillingCycle());

        // GlobalExceptionHandler mapea las excepciones específicas a HTTP status:
        //  - EmailNotVerifiedException → 412
        //  - OwnerAlreadyExistsException → 409
        //  - BadRequestException → 400 (plan upgrade bypass, price tamper)
        //  - IllegalArgumentException → 400 (validation defensiva)
        //  - DataIntegrityViolationException → 409 (duplicate owner_id — race condition double-submit)
        //  - cualquier otra excepción → GlobalExceptionHandler.handleGenericException → 500
        //
        // R-46 (2026-05-09): catch genérico removido. Un catch (Exception e) que retorna 500
        // inline intercepta DataIntegrityViolationException ANTES de que llegue al
        // GlobalExceptionHandler, convirtiendo la race condition de double-submit en un 500
        // en lugar del 409 correcto. El GlobalExceptionHandler ya tiene handleGenericException
        // como fallback 500 para excepciones no mapeadas — el catch redundante no agrega defensa.
        WizardSubmitResponseDTO response = businessOnboardingService.submitWizard(request, currentUser);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
