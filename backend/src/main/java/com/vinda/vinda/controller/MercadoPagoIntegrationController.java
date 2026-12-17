package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.payment.MpAccountInfoDTO;
import com.vinda.vinda.model.dto.payment.PaymentIntegrationStatusDTO;
import com.vinda.vinda.model.dto.payment.PendingMpPaymentsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.MercadoPagoPaymentService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Controller for MercadoPago OAuth integration.
 *
 * Endpoints:
 *   GET /api/integrations/mercadopago/connect        → redirect owner to MP auth page
 *   GET /api/integrations/mercadopago/callback       → MP returns code here (public — no JWT)
 *   GET /api/integrations/mercadopago/status         → check if company has MP connected
 *   DELETE /api/integrations/mercadopago/disconnect  → disconnect MP account
 *
 * Only OWNER role can connect/disconnect. Status is readable by owners.
 */
@Slf4j
@RestController
@RequestMapping("/api/integrations/mercadopago")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class MercadoPagoIntegrationController {

    private final MercadoPagoPaymentService mercadoPagoPaymentService;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;
    private final CompanyRepository companyRepository;

    @Value("${vinda.public-web-base-url:https://vinda.app}")
    private String publicWebBaseUrl;

    /**
     * Returns the MercadoPago OAuth authorization URL for the owner's company.
     * The frontend navigates to this URL to initiate the OAuth flow.
     *
     * GET /api/integrations/mercadopago/connect
     * Response: { "authUrl": "https://auth.mercadopago.com/authorization?..." }
     */
    @GetMapping("/connect")
    public ResponseEntity<java.util.Map<String, String>> initiateConnect() {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER para integraciones de pago
        Company company = resolveOwnerOrSupervisorCompany(user);

        String authUrl = mercadoPagoPaymentService.buildAuthorizationUrl(company, publicWebBaseUrl);
        log.info("Providing MP OAuth URL for company {}", company.getId());
        return ResponseEntity.ok(java.util.Map.of("authUrl", authUrl));
    }

    /**
     * OAuth callback — MercadoPago redirects here after the owner authorizes VINDA.
     * This endpoint is PUBLIC (no JWT) because the redirect comes from MercadoPago's servers.
     *
     * GET /api/integrations/mercadopago/callback?code=XXX&state=company_123
     */
    @PreAuthorize("permitAll()")
    @GetMapping("/callback")
    public void handleCallback(
            @RequestParam String code,
            @RequestParam(required = false) String state,
            HttpServletResponse response) throws IOException {

        log.info("MP OAuth callback received: state={}", state);

        // S-31: Validate state format ("company_{id}_{nonce}") and verify nonce matches stored value.
        // validateOAuthState() also consumes the nonce to prevent replay attacks.
        Long companyId = mercadoPagoPaymentService.validateOAuthState(state);
        if (companyId == null) {
            log.error("MP OAuth callback: invalid, expired, or replayed state parameter: {}", state);
            response.sendRedirect(publicWebBaseUrl + "/owner/company-settings?tab=integrations&mp_error=invalid_state");
            return;
        }

        // Verify the company actually exists (defense in depth — nonce already tied to a real company)
        if (!companyRepository.existsById(companyId)) {
            log.error("MP OAuth callback: state references non-existent company: {}", companyId);
            response.sendRedirect(publicWebBaseUrl + "/owner/company-settings?tab=integrations&mp_error=invalid_state");
            return;
        }

        try {
            mercadoPagoPaymentService.handleOAuthCallback(code, companyId, publicWebBaseUrl);
            response.sendRedirect(publicWebBaseUrl + "/owner/company-settings?tab=integrations&mp_connected=true");
        } catch (Exception e) {
            log.error("MP OAuth callback error for company {}: {}", companyId, e.getMessage(), e);
            response.sendRedirect(publicWebBaseUrl + "/owner/company-settings?tab=integrations&mp_error=oauth_failed");
        }
    }

    /**
     * Returns the current MercadoPago connection status for the authenticated owner's company.
     * GET /api/integrations/mercadopago/status
     */
    @GetMapping("/status")
    public ResponseEntity<PaymentIntegrationStatusDTO> getStatus() {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER para integraciones de pago
        Company company = resolveOwnerOrSupervisorCompany(user);

        return ResponseEntity.ok(mercadoPagoPaymentService.getStatus(company));
    }

    /**
     * Returns the count and total pending amount of appointments awaiting MercadoPago deposit
     * collection for the authenticated owner's company.
     *
     * Used by DisconnectMpConfirmModal to warn the owner about cobros en limbo before disconnecting.
     * Safe to call even when MP is not connected — returns count=0 / totalAmount=0 in that case.
     *
     * GET /api/integrations/mercadopago/pending-payments
     */
    @GetMapping("/pending-payments")
    public ResponseEntity<PendingMpPaymentsDTO> pendingPayments() {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        // Multi-tenant R-04: la company se deduce del owner autenticado, NO de un param del cliente.
        // Esto evita que un owner pueda consultar los pendientes de otra empresa.
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER para integraciones de pago
        Company company = resolveOwnerOrSupervisorCompany(user);

        return ResponseEntity.ok(mercadoPagoPaymentService.getPendingPaymentsForCompany(company));
    }

    /**
     * Returns public profile data from the connected MercadoPago account for the authenticated owner.
     *
     * Calls GET /users/me on the MercadoPago API using the company's stored access token.
     * The access token is NEVER included in the response — only the 5 public profile fields.
     *
     * GET /api/integrations/mercadopago/account-info
     * Response 200: { email, fullName, nickname, mpUserId, countryId }
     * Response 422: if no active MP integration exists for this company (IllegalStateException → GlobalExceptionHandler maps to 422)
     * Response 502: if the MP API call fails (token expired and refresh failed, or MP down)
     */
    @GetMapping("/account-info")
    public ResponseEntity<MpAccountInfoDTO> getAccountInfo() {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        // R-04 multi-tenant: company se deriva del JWT del owner autenticado — sin parámetros externos
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER para integraciones de pago
        Company company = resolveOwnerOrSupervisorCompany(user);

        return ResponseEntity.ok(mercadoPagoPaymentService.getMpAccountInfo(company));
    }

    /**
     * Disconnects the MercadoPago account from the company.
     * DELETE /api/integrations/mercadopago/disconnect
     */
    @DeleteMapping("/disconnect")
    public ResponseEntity<Void> disconnect() {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER para integraciones de pago
        Company company = resolveOwnerOrSupervisorCompany(user);

        mercadoPagoPaymentService.disconnect(company);
        return ResponseEntity.noContent().build();
    }

    // ==================== Private helpers ====================
    // (parseCompanyId removed — state validation now done via mercadoPagoPaymentService.validateOAuthState()
    //  which also verifies the nonce. See MercadoPagoPaymentServiceImpl.validateOAuthState)

    /**
     * Q-O3=C (2026-05-22): SUPERVISOR tiene los mismos accesos que OWNER.
     * Resuelve la empresa del usuario autenticado: busca OWNER primero, luego SUPERVISOR.
     * Multi-tenant safe: el caller solo puede acceder a la empresa donde está enrollado.
     */
    private Company resolveOwnerOrSupervisorCompany(com.vinda.vinda.model.entity.UserAccount user) {
        return userCompanyContextService.getOwnerCompany(user)
                .or(() -> userCompanyContextService.getCompaniesByRole(
                        user, com.vinda.vinda.model.enums.UserRole.SUPERVISOR).stream().findFirst())
                .orElseThrow(() -> new IllegalStateException(
                        "El usuario no es dueño ni supervisor de ninguna empresa."));
    }
}
