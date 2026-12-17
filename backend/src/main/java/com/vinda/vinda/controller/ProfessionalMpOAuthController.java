package com.vinda.vinda.controller;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.mercadopago.client.oauth.OauthClient;
import com.mercadopago.client.user.UserClient;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.oauth.CreateOauthCredential;
import com.mercadopago.resources.oauth.RefreshOauthCredential;
import com.mercadopago.resources.user.User;
import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.professional.ProfessionalMpOAuthStatusDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Controller para el flujo OAuth de MercadoPago de profesionales individuales.
 *
 * Permite a un OWNER configurar que un profesional de su empresa reciba pagos
 * directamente en su cuenta MP (split marketplace modelo 1:1 — Camino B LF-6).
 *
 * Endpoints:
 *   GET /api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/connect
 *     → owner inicia OAuth para ese profesional (redirige a MP)
 *   GET /api/professionals/mp-oauth/callback
 *     → MP redirige aquí con code + state (público — no JWT)
 *   GET /api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/status
 *     → owner consulta estado de OAuth del profesional
 *   DELETE /api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/disconnect
 *     → owner desconecta el OAuth del profesional
 *
 * Nota: Solo OWNER puede iniciar/revocar OAuth de profesionales.
 * El profesional debe estar asignado a la empresa del owner (multi-tenant R-04).
 *
 * (LF-6 2026-04-28)
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class ProfessionalMpOAuthController {

    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final UserAccountService userAccountService;
    private final UserCompanyContextService userCompanyContextService;
    private final SecurityUtils securityUtils;

    @Value("${mercadopago.client-secret}")
    private String clientSecret;

    @Value("${vinda.public-web-base-url:https://vinda.app}")
    private String publicWebBaseUrl;

    /**
     * Short-lived nonce store: "professionalId_companyId" → nonce.
     * OAuth flows must complete within 10 minutes or the nonce expires.
     * Format: "prof_{professionalId}_{companyId}_{nonce}"
     *
     * R-3 fix (2026-05-06): replaced ConcurrentHashMap (no TTL, memory leak on abandoned flows)
     * with Caffeine Cache — same pattern as MercadoPagoPaymentServiceImpl.oauthNonceCache.
     * expireAfterWrite(10min): nonces that never complete the callback are evicted automatically,
     * preventing OOM from N abandoned OAuth flows pinning N entries forever.
     * maximumSize(1_000): caps memory regardless of expiry; attacker with N professionals can't OOM.
     *
     * Not clustered (in-memory only) — acceptable for V1.0 single-instance deployment.
     * If VINDA goes multi-instance, migrate to Redis (same pattern as oauthNonceCache in MP service).
     */
    private final Cache<String, String> oauthNonceStore = Caffeine.newBuilder()
            .maximumSize(1_000)
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .build();

    // ==================== Initiate OAuth ====================

    /**
     * Owner inicia el flujo OAuth para conectar la cuenta MP de un profesional.
     *
     * GET /api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/connect
     *
     * Response: { "authUrl": "https://auth.mercadopago.com/authorization?state=prof_X_Y_NONCE..." }
     */
    @GetMapping("/api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/connect")
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, String>> initiateOAuth(
            @PathVariable Long companyId,
            @PathVariable Long professionalId) throws MPApiException, MPException {

        // Validate the professional belongs to this company (R-04 multi-tenant)
        validateProfessionalBelongsToCompany(professionalId, companyId);

        // SEC-NONCE-128: nonce de 128 bits (16 bytes SecureRandom) para prevenir birthday collision.
        // Antes era substring(0,12) de UUID = 48 bits — insuficiente. Ver MercadoPagoPaymentServiceImpl (mismo fix).
        byte[] nonceBytes = new byte[16];
        new SecureRandom().nextBytes(nonceBytes);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(nonceBytes);
        String stateKey = professionalId + "_" + companyId;
        // Caffeine Cache.put() — thread-safe, TTL-bounded (expireAfterWrite 10min)
        oauthNonceStore.put(stateKey, nonce);

        String state = "prof_" + professionalId + "_" + companyId + "_" + nonce;
        String redirectUri = buildProfessionalRedirectUri();

        MPRequestOptions appRequestOptions = MPRequestOptions.builder()
                .accessToken(clientSecret)
                .build();
        OauthClient oauthClient = new OauthClient();
        // Use the same SDK method — it builds the full auth URL with client_id + redirect_uri + state
        String authUrl = oauthClient.getAuthorizationURL(redirectUri, state);

        log.info("Professional MP OAuth initiated: professionalId={}, companyId={}", professionalId, companyId);
        return ResponseEntity.ok(Map.of("authUrl", authUrl));
    }

    // ==================== OAuth Callback ====================

    /**
     * MP redirige aquí con code + state tras autorización del profesional.
     * Endpoint PÚBLICO — no requiere JWT (viene desde MP).
     *
     * GET /api/professionals/mp-oauth/callback?code=XXX&state=prof_P_C_NONCE
     */
    @GetMapping("/api/professionals/mp-oauth/callback")
    @PreAuthorize("permitAll()")
    @Transactional
    public void handleCallback(
            @RequestParam String code,
            @RequestParam(required = false) String state,
            HttpServletResponse response) throws IOException {

        log.info("Professional MP OAuth callback received: state={}", state);

        // Parse and validate state: "prof_{professionalId}_{companyId}_{nonce}"
        long[] ids = parseAndValidateState(state);
        if (ids == null) {
            log.error("Professional MP OAuth callback: invalid or expired state: {}", state);
            response.sendRedirect(publicWebBaseUrl + "/owner/professionals?mp_error=invalid_state");
            return;
        }
        long professionalId = ids[0];
        long companyId = ids[1];

        try {
            String redirectUri = buildProfessionalRedirectUri();
            MPRequestOptions appRequestOptions = MPRequestOptions.builder()
                    .accessToken(clientSecret)
                    .build();
            OauthClient oauthClient = new OauthClient();
            CreateOauthCredential credential = oauthClient.createCredential(code, redirectUri, appRequestOptions);

            // Load professional and update OAuth fields
            ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                    .orElse(null);
            if (professional == null) {
                log.error("Professional MP OAuth callback: professionalId {} not found", professionalId);
                response.sendRedirect(publicWebBaseUrl + "/owner/professionals?mp_error=not_found");
                return;
            }

            professional.setMpAccessToken(credential.getAccessToken());
            professional.setMpRefreshToken(credential.getRefreshToken());
            // LF-7 Q5=A (2026-05-16): poblar mpUserId del profesional con una llamada a /users/me.
            // Esto es OBLIGATORIO bajo modelo Laura — el cross-tenant guard del webhook del saldo
            // restante usa mpUserId para reconocer pagos legítimos a la cuenta MP del profesional.
            // Sin esto, todos los webhooks del resto cuando split activo serían rechazados como
            // "mismatch" (los logs mostrarían el bug pero los turnos quedarían en limbo).
            //
            // SDK MP 2.1.28: UserClient.get(MPRequestOptions) hace GET /users/me con el bearer token
            // del profesional (NO el del marketplace VINDA — usamos el access_token recién obtenido).
            // Si falla, NO bloqueamos el flujo: logueamos warning y mpUserId queda null.
            // El owner puede reconectar al profesional más tarde y reintentar.
            String professionalMpUserId = null;
            try {
                MPRequestOptions profRequestOptions = MPRequestOptions.builder()
                        .accessToken(credential.getAccessToken())
                        .build();
                UserClient userClient = new UserClient();
                User mpUser = userClient.get(profRequestOptions);
                if (mpUser != null && mpUser.getId() != null) {
                    professionalMpUserId = String.valueOf(mpUser.getId());
                    log.info("Professional {} mpUserId populated via /users/me: {}",
                            professionalId, professionalMpUserId);
                }
            } catch (MPApiException | MPException userFetchErr) {
                // Defensive: no bloqueamos el OAuth callback por una falla al obtener user.id.
                // El owner puede ejecutar la reconexión más tarde para reintentar.
                log.warn("Professional {} /users/me fetch failed during OAuth callback: {}. " +
                        "mpUserId queda null — los webhooks del saldo restante podrían rechazarse " +
                        "hasta que el owner reconecte al profesional.",
                        professionalId, userFetchErr.getMessage());
            }
            professional.setMpUserId(professionalMpUserId);

            // Tokens expire in expiresIn seconds (typically 6 months = ~15_552_000 seconds)
            if (credential.getExpiresIn() != null && credential.getExpiresIn() > 0) {
                professional.setMpTokenExpiresAt(TimezoneUtils.nowDateTimeFallback().plusSeconds(credential.getExpiresIn()));
            }
            // Activate split for this professional after successful OAuth
            professional.setMarketplaceSplitActive(true);

            professionalProfileRepository.save(professional);
            log.info("Professional {} MP OAuth completed successfully. mpUserId={}", professionalId, professional.getMpUserId());

            response.sendRedirect(publicWebBaseUrl + "/owner/companies/" + companyId + "/professionals?mp_connected=true&professionalId=" + professionalId);

        } catch (MPApiException | MPException e) {
            log.error("Professional {} MP OAuth error: {}", professionalId, e.getMessage(), e);
            response.sendRedirect(publicWebBaseUrl + "/owner/companies/" + companyId + "/professionals?mp_error=oauth_failed");
        }
    }

    // ==================== Status ====================

    /**
     * Consulta el estado de OAuth MP del profesional.
     *
     * GET /api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/status
     */
    @GetMapping("/api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/status")
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    @Transactional(readOnly = true)
    public ResponseEntity<ProfessionalMpOAuthStatusDTO> getStatus(
            @PathVariable Long companyId,
            @PathVariable Long professionalId) {

        validateProfessionalBelongsToCompany(professionalId, companyId);

        ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Profesional", professionalId));

        boolean hasOAuth = professional.getMpAccessToken() != null && !professional.getMpAccessToken().isBlank();
        boolean splitActive = Boolean.TRUE.equals(professional.getMarketplaceSplitActive());

        return ResponseEntity.ok(ProfessionalMpOAuthStatusDTO.builder()
                .professionalId(professionalId)
                .mpConnected(hasOAuth)
                .marketplaceSplitActive(splitActive)
                .mpUserId(professional.getMpUserId())
                .payoutAliasLabel(professional.getPayoutAliasLabel())
                .mpTokenExpiresAt(professional.getMpTokenExpiresAt())
                .build());
    }

    // ==================== Disconnect ====================

    /**
     * Owner desconecta el OAuth MP del profesional.
     * Limpia los campos OAuth y desactiva el split para ese profesional.
     *
     * DELETE /api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/disconnect
     */
    @DeleteMapping("/api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/disconnect")
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    @Transactional
    public ResponseEntity<Void> disconnect(
            @PathVariable Long companyId,
            @PathVariable Long professionalId) {

        validateProfessionalBelongsToCompany(professionalId, companyId);

        ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Profesional", professionalId));

        professional.setMpAccessToken(null);
        professional.setMpRefreshToken(null);
        professional.setMpTokenExpiresAt(null);
        professional.setMpUserId(null);
        professional.setMarketplaceSplitActive(false);
        professionalProfileRepository.save(professional);

        log.info("Professional {} MP OAuth disconnected by owner of company {}", professionalId, companyId);
        return ResponseEntity.noContent().build();
    }

    // ==================== Update payout alias label ====================

    /**
     * Owner actualiza el label descriptivo del alias del profesional.
     *
     * PATCH /api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/alias
     * Body: { "payoutAliasLabel": "barbie.psi" }
     */
    @PatchMapping("/api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/alias")
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    @Transactional
    public ResponseEntity<Void> updateAliasLabel(
            @PathVariable Long companyId,
            @PathVariable Long professionalId,
            @RequestBody Map<String, String> body) {

        validateProfessionalBelongsToCompany(professionalId, companyId);

        ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Profesional", professionalId));

        String label = body.get("payoutAliasLabel");
        if (label != null && label.length() > 100) {
            throw new IllegalArgumentException("El alias no puede superar 100 caracteres.");
        }
        professional.setPayoutAliasLabel(label);
        professionalProfileRepository.save(professional);

        log.info("Professional {} payout alias label updated to '{}' by owner of company {}", professionalId, label, companyId);
        return ResponseEntity.noContent().build();
    }

    // ==================== Private helpers ====================

    /**
     * Validates that the professional is actively assigned to the given company.
     * Throws AccessDeniedException if not (R-04 multi-tenant guard).
     */
    private void validateProfessionalBelongsToCompany(Long professionalId, Long companyId) {
        boolean exists = assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(professionalId, companyId).isPresent();
        if (!exists) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "El profesional no pertenece a esta empresa.");
        }
    }

    /**
     * Parses and validates the OAuth state for professional flows.
     * Expected format: "prof_{professionalId}_{companyId}_{nonce}"
     *
     * Returns [professionalId, companyId] if valid, or null if invalid/expired/replayed.
     * R-3: Caffeine.getIfPresent() returns null if key expired — same semantics as Map.get()
     * but with automatic TTL eviction. invalidate() removes the nonce to prevent replay.
     */
    private long[] parseAndValidateState(String state) {
        if (state == null || !state.startsWith("prof_")) return null;
        String[] parts = state.split("_");
        // Expected: ["prof", "{professionalId}", "{companyId}", "{nonce}"]
        if (parts.length < 4) return null;
        try {
            long professionalId = Long.parseLong(parts[1]);
            long companyId = Long.parseLong(parts[2]);
            String receivedNonce = parts[3];
            String stateKey = professionalId + "_" + companyId;
            // Caffeine.getIfPresent(): returns null if key absent or expired (R-3: TTL-based expiry)
            String expectedNonce = oauthNonceStore.getIfPresent(stateKey);
            if (expectedNonce == null || !expectedNonce.equals(receivedNonce)) {
                log.warn("Professional MP OAuth: invalid or expired nonce for prof={}, company={}", professionalId, companyId);
                return null;
            }
            // Consume nonce to prevent replay — Caffeine.invalidate() equivalent to Map.remove()
            oauthNonceStore.invalidate(stateKey);
            return new long[]{professionalId, companyId};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String buildProfessionalRedirectUri() {
        // Must be registered in MP app dashboard as an allowed redirect URI.
        // Different from the company OAuth redirect to avoid state confusion.
        return publicWebBaseUrl + "/api/professionals/mp-oauth/callback";
    }
}
