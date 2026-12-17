package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.onboarding.TierPreviewRequestDTO;
import com.vinda.vinda.model.dto.onboarding.TierPreviewResponseDTO;
import com.vinda.vinda.service.BusinessOnboardingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Endpoint público de preview del tier deducido (sin crear recursos).
 *
 * <p><b>Refactor 2026-05-06 (flujo único de registro):</b> este controller fue
 * partido en dos. La parte protegida ({@code POST /wizard}) se movió a
 * {@link com.vinda.vinda.controller.owner.OwnerBusinessOnboardingController} bajo
 * {@code /api/owner/business-onboarding/wizard}. Sólo {@code /tier-preview}
 * permanece público — útil pre-login para mostrar plan recomendado en landing
 * sin exigir registro previo.
 *
 * <p>Path base: {@code /api/public/business-onboarding} — cubierto por la regla
 * {@code .requestMatchers("/api/public/**").permitAll()} en SecurityConfig.
 *
 * <p>Rate limiting aplicado por {@link com.vinda.vinda.filter.RateLimitFilter} vía
 * Bucket4j (cae en general bucket — solo lectura, sin creación de recursos).
 *
 * <p>Endpoint:
 * <ul>
 *   <li>POST {@code /tier-preview} — preview del tier deducido sin crear recursos.</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/public/business-onboarding")
@RequiredArgsConstructor
@Tag(name = "Business Onboarding (Public)", description = "Preview tier sin crear recursos (sin JWT)")
public class BusinessOnboardingController {

    private final BusinessOnboardingService businessOnboardingService;

    @Operation(
            summary = "Preview tier sin crear recursos",
            description = "Cross-check del tier deducido localmente por el frontend. " +
                    "El frontend usa esto como verificación; si el backend está caído, " +
                    "usa computeTierLocally() como fallback silente."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tier deducido + flag Enterprise"),
            @ApiResponse(responseCode = "400", description = "Validación falló")
    })
    @PostMapping("/tier-preview")
    public ResponseEntity<TierPreviewResponseDTO> tierPreview(
            @Valid @RequestBody TierPreviewRequestDTO request) {

        log.debug("[BizOnboarding] POST /tier-preview sucursales={} profes={} planeaCrecer={}",
                request.getSucursales(), request.getProfesionales(), request.getPlaneaCrecer());

        try {
            TierPreviewResponseDTO response = businessOnboardingService.previewTier(request);
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("[BizOnboarding] Tier preview validation error: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();

        } catch (Exception e) {
            log.error("[BizOnboarding] Unexpected error in tierPreview", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
}
