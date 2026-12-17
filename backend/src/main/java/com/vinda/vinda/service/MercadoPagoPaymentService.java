package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.payment.MpAccountInfoDTO;
import com.vinda.vinda.model.dto.payment.PaymentIntegrationStatusDTO;
import com.vinda.vinda.model.dto.payment.PaymentPreferenceResponseDTO;
import com.vinda.vinda.model.dto.payment.PendingMpPaymentsDTO;
import com.vinda.vinda.model.entity.Company;

/**
 * Service interface for MercadoPago payment integration.
 *
 * Responsibilities:
 * - OAuth connection / disconnection (per company)
 * - Checkout Pro preference creation
 * - Webhook processing (payment status updates)
 * - Connection status queries
 */
public interface MercadoPagoPaymentService {

    /**
     * Returns the OAuth authorization URL the company owner must visit
     * to grant VINDA access to their MercadoPago account.
     *
     * The state parameter includes a random nonce: "company_{id}_{nonce}"
     * The nonce is stored server-side and validated in validateOAuthState().
     *
     * @param company  company initiating the OAuth flow
     * @param baseUrl  public base URL of VINDA (for building the redirect URI)
     * @return full authorization URL including state, client_id, and redirect_uri
     */
    String buildAuthorizationUrl(Company company, String baseUrl);

    /**
     * Validates the OAuth state parameter received in the callback.
     * Checks that: (1) format is "company_{id}_{nonce}", (2) nonce matches
     * the stored value for that companyId, (3) nonce has not expired.
     *
     * @param state  raw state string from the callback query param
     * @return companyId extracted from state, or null if invalid/expired
     */
    Long validateOAuthState(String state);

    /**
     * Exchanges the OAuth authorization code for access + refresh tokens and
     * persists the PaymentIntegration for the company.
     *
     * @param code      authorization code from MercadoPago callback
     * @param companyId ID of the company performing the OAuth flow
     * @param baseUrl   public base URL (needed to build the same redirect_uri as in step 1)
     */
    void handleOAuthCallback(String code, Long companyId, String baseUrl);

    /**
     * Disconnects the MercadoPago integration for the given company.
     * Sets isActive = false; does not delete so history is preserved.
     */
    void disconnect(Company company);

    /**
     * Returns the count and total amount of appointments with a pending MercadoPago
     * deposit (onlinePaymentStatus = PENDING, provider = MERCADOPAGO) for the given company.
     *
     * Used by the disconnect confirmation modal to warn the owner about cobros en limbo.
     * Never throws: if the company has no MP integration, returns count=0 / totalAmount=0.
     *
     * @param company company whose pending payments to count
     * @return DTO with count, totalAmount (ARS), and currency
     */
    PendingMpPaymentsDTO getPendingPaymentsForCompany(Company company);

    /**
     * Returns the current connection status for a company.
     */
    PaymentIntegrationStatusDTO getStatus(Company company);

    /**
     * Fetches account information from the MercadoPago API for the connected account of the given company.
     *
     * Calls GET https://api.mercadopago.com/users/me with the company's stored access token.
     * Returns the 5 public profile fields (email, fullName, nickname, mpUserId, countryId).
     *
     * The accessToken is NEVER included in the returned DTO — only public profile data.
     *
     * @param company company whose MP account to query
     * @return account info DTO with public profile fields
     * @throws IllegalStateException if no active PaymentIntegration exists for the company
     * @throws org.springframework.web.server.ResponseStatusException 502 BAD_GATEWAY if the MP API call fails
     */
    MpAccountInfoDTO getMpAccountInfo(Company company);

    /**
     * Creates a MercadoPago Checkout Pro payment preference for the given appointment.
     *
     * The amount charged is determined by the service configuration:
     * - If service.depositRequired = true and service.depositAmount is set → charge deposit
     * - If service.depositRequired = true and no depositAmount → charge full service.price
     * - If service.depositRequired = false → this method should not be called
     *
     * @param appointmentId ID of the appointment being paid
     * @param company       company whose MP credentials to use
     * @param baseUrl       public base URL for back_urls and notification_url
     * @return preference response with init_point URL
     */
    PaymentPreferenceResponseDTO createPreference(Long appointmentId, Company company, String baseUrl);

    /**
     * Processes an incoming webhook notification from MercadoPago.
     *
     * Verifies the payment, updates the appointment's onlinePaymentStatus to APPROVED,
     * and saves the mp_payment_id for audit purposes.
     *
     * @param topic     webhook topic (e.g. "payment")
     * @param resourceId resource ID from the webhook (payment ID)
     */
    void processWebhook(String topic, String resourceId);
}
