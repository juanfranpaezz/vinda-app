package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidPaypalCredentialsException;
import com.vinda.vinda.exception.PaypalAuthException;
import com.vinda.vinda.exception.PaypalConnectionException;
import com.vinda.vinda.exception.PaypalRetriableException;
import com.vinda.vinda.model.dto.professional.ProfessionalPaypalConnectRequest;
import com.vinda.vinda.model.dto.professional.ProfessionalPaypalStatusDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.paypal.PaypalApiClient;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * Controller para gestión de credenciales PayPal del profesional empleado.
 *
 * <p>Permite al OWNER configurar que un profesional reciba pagos USD en su propia cuenta PayPal Business
 * (modelo split por profesional — LF-7 Q3=B 2026-05-16).
 *
 * <p>A diferencia del MP OAuth controller, NO hay handshake con PayPal: el owner pega clientId + secret
 * directamente. El backend valida las credenciales contra {@code /v1/oauth2/token} antes de persistir
 * (mismo patrón que la empresa).
 *
 * <p>Endpoints:
 * <ul>
 *   <li>POST {@code /api/owner/companies/{companyId}/professionals/{professionalId}/paypal/connect} — guardar credenciales</li>
 *   <li>GET {@code .../paypal/status} — consultar estado</li>
 *   <li>DELETE {@code .../paypal/disconnect} — limpiar credenciales</li>
 *   <li>PATCH {@code .../paypal/alias} — actualizar label informativo</li>
 * </ul>
 *
 * <p>Solo OWNER puede operar — el profesional empleado NO conecta por sí mismo (igual que MP).
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class ProfessionalPaypalController {

    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final PaypalApiClient paypalApiClient;

    @Value("${paypal.api.base-url.live:https://api-m.paypal.com}")
    private String paypalLiveBaseUrl;

    @Value("${paypal.api.base-url.sandbox:https://api-m.sandbox.paypal.com}")
    private String paypalSandboxBaseUrl;

    // ==================== Connect ====================

    /**
     * POST /api/owner/companies/{companyId}/professionals/{professionalId}/paypal/connect
     *
     * <p>Body: {@link ProfessionalPaypalConnectRequest}. Valida las credenciales contra PayPal
     * /v1/oauth2/token ANTES de persistir. Si validación falla, no se guarda nada (idempotente).
     */
    @PostMapping("/api/owner/companies/{companyId}/professionals/{professionalId}/paypal/connect")
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    @Transactional
    public ResponseEntity<ProfessionalPaypalStatusDTO> connect(
            @PathVariable Long companyId,
            @PathVariable Long professionalId,
            @Valid @RequestBody ProfessionalPaypalConnectRequest request) {

        validateProfessionalBelongsToCompany(professionalId, companyId);

        ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new EntityNotFoundException("Profesional", professionalId));

        String mode = request.getPaypalMode() != null && !request.getPaypalMode().isBlank()
                ? request.getPaypalMode()
                : "LIVE";

        // Validación contra PayPal ANTES de persistir — si credenciales malas o modo cruzado,
        // PayPal devuelve 401 → InvalidPaypalCredentialsException → 400 al frontend.
        validateCredentialsAgainstPaypal(request.getPaypalClientId(), request.getPaypalClientSecret(), mode);

        professional.setPaypalClientId(request.getPaypalClientId());
        // JPA converter encripta el secret automáticamente al persistir.
        professional.setPaypalClientSecretEncrypted(request.getPaypalClientSecret());
        professional.setPaypalMode(mode);
        professional.setPaypalSplitActive(true);
        if (request.getPayoutAliasLabel() != null) {
            professional.setPaypalPayoutAliasLabel(request.getPayoutAliasLabel());
        }

        professionalProfileRepository.save(professional);

        log.info("PayPal connected for professional {} (company {}, mode={})",
                professionalId, companyId, mode);

        return ResponseEntity.ok(buildStatusDto(professional));
    }

    // ==================== Status ====================

    @GetMapping("/api/owner/companies/{companyId}/professionals/{professionalId}/paypal/status")
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    @Transactional(readOnly = true)
    public ResponseEntity<ProfessionalPaypalStatusDTO> getStatus(
            @PathVariable Long companyId,
            @PathVariable Long professionalId) {

        validateProfessionalBelongsToCompany(professionalId, companyId);

        ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new EntityNotFoundException("Profesional", professionalId));

        return ResponseEntity.ok(buildStatusDto(professional));
    }

    // ==================== Disconnect ====================

    @DeleteMapping("/api/owner/companies/{companyId}/professionals/{professionalId}/paypal/disconnect")
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    @Transactional
    public ResponseEntity<Void> disconnect(
            @PathVariable Long companyId,
            @PathVariable Long professionalId) {

        validateProfessionalBelongsToCompany(professionalId, companyId);

        ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new EntityNotFoundException("Profesional", professionalId));

        professional.setPaypalClientId(null);
        professional.setPaypalClientSecretEncrypted(null);
        professional.setPaypalMerchantId(null);
        professional.setPaypalSplitActive(false);
        // Mantenemos paypalMode (default LIVE) y paypalPayoutAliasLabel — son informativos.

        professionalProfileRepository.save(professional);

        log.info("PayPal disconnected for professional {} (company {})", professionalId, companyId);
        return ResponseEntity.noContent().build();
    }

    // ==================== Update alias ====================

    @PatchMapping("/api/owner/companies/{companyId}/professionals/{professionalId}/paypal/alias")
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    @Transactional
    public ResponseEntity<Void> updateAlias(
            @PathVariable Long companyId,
            @PathVariable Long professionalId,
            @RequestBody java.util.Map<String, String> body) {

        validateProfessionalBelongsToCompany(professionalId, companyId);

        ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new EntityNotFoundException("Profesional", professionalId));

        String alias = body.get("payoutAliasLabel");
        if (alias != null && alias.length() > 100) {
            throw new IllegalArgumentException("El alias no puede superar 100 caracteres.");
        }
        professional.setPaypalPayoutAliasLabel(alias);
        professionalProfileRepository.save(professional);

        return ResponseEntity.noContent().build();
    }

    // ==================== Private helpers ====================

    private void validateProfessionalBelongsToCompany(Long professionalId, Long companyId) {
        boolean exists = assignmentRepository
                .findByProfessionalIdAndCompanyIdAndIsActiveTrue(professionalId, companyId).isPresent();
        if (!exists) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "El profesional no pertenece a esta empresa.");
        }
    }

    /**
     * Valida credenciales PayPal del profesional contra /v1/oauth2/token.
     * Mismo patrón que {@code PaypalPaymentServiceImpl#validateCredentialsAgainstPaypal} pero
     * a nivel profesional. Mapea excepciones PayPal → user-facing castellano.
     */
    private void validateCredentialsAgainstPaypal(String clientId, String clientSecret, String mode) {
        String baseUrl = "SANDBOX".equalsIgnoreCase(mode) ? paypalSandboxBaseUrl : paypalLiveBaseUrl;
        try {
            String accessToken = paypalApiClient.getAccessToken(baseUrl, clientId, clientSecret);
            if (accessToken == null || accessToken.isBlank()) {
                throw new PaypalConnectionException(
                        "PayPal respondió OK pero sin access token. Intentá de nuevo en unos minutos.");
            }
        } catch (PaypalAuthException e) {
            log.warn("PayPal professional connect validation rejected (401) — credenciales o modo inválidos");
            throw new InvalidPaypalCredentialsException(
                    "Las credenciales del profesional no son válidas. Verificá clientId/secret y que el modo (LIVE/SANDBOX) coincida.", e);
        } catch (PaypalRetriableException e) {
            log.warn("PayPal professional connect validation could not complete — PayPal unavailable httpStatus={}",
                    e.getHttpStatus());
            throw new PaypalConnectionException(
                    "No pudimos validar las credenciales con PayPal en este momento. Intentá de nuevo en unos minutos.", e);
        }
    }

    /**
     * Construye DTO de estado desde la entidad. Centralizado para que connect/status devuelvan
     * la misma estructura. Nunca expone el secret ni el clientId completo.
     */
    private ProfessionalPaypalStatusDTO buildStatusDto(ProfessionalProfile professional) {
        String clientId = professional.getPaypalClientId();
        String clientIdMasked = null;
        if (clientId != null && !clientId.isBlank()) {
            if (clientId.length() > 10) {
                clientIdMasked = clientId.substring(0, 4) + "..." + clientId.substring(clientId.length() - 3);
            } else {
                clientIdMasked = clientId;
            }
        }
        boolean configured = clientId != null && !clientId.isBlank();
        return ProfessionalPaypalStatusDTO.builder()
                .professionalId(professional.getId())
                .paypalConfigured(configured)
                .paypalSplitActive(Boolean.TRUE.equals(professional.getPaypalSplitActive()))
                .mode(professional.getPaypalMode() != null ? professional.getPaypalMode() : "LIVE")
                .clientIdMasked(clientIdMasked)
                .merchantId(professional.getPaypalMerchantId())
                .payoutAliasLabel(professional.getPaypalPayoutAliasLabel())
                .build();
    }
}
