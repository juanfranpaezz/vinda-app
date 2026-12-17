package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.payment.CreatePaymentPreferenceRequestDTO;
import com.vinda.vinda.model.dto.payment.PaymentPreferenceResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.MercadoPagoPaymentService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.impl.MercadoPagoWebhookVerifier;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Controller for payment operations (Checkout Pro preferences and webhooks).
 *
 * Endpoints:
 *   POST /api/payments/create-preference  → create MP Checkout Pro preference (authenticated)
 *   POST /api/payments/webhook            → MP webhook receiver (public — server-to-server)
 */
// SEC-4: Class-level @PreAuthorize ensures any new method requires authentication by default.
// The webhook endpoint overrides this with explicit @PreAuthorize("permitAll()").
@Slf4j
@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class PaymentController {

    private final MercadoPagoPaymentService mercadoPagoPaymentService;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;
    private final MercadoPagoWebhookVerifier webhookVerifier;
    private final AppointmentRepository appointmentRepository;
    private final ClientProfileService clientProfileService;

    @Value("${vinda.public-web-base-url:https://vinda.app}")
    private String publicWebBaseUrl;

    /**
     * Creates a MercadoPago Checkout Pro preference for an appointment.
     *
     * Called by the client's booking flow when the service requires a deposit (D4).
     * Returns the init_point URL the frontend should redirect to.
     *
     * POST /api/payments/create-preference
     */
    @PostMapping("/create-preference")
    public ResponseEntity<PaymentPreferenceResponseDTO> createPreference(
            @Valid @RequestBody CreatePaymentPreferenceRequestDTO request) {

        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);

        // FIX-9: Derive company from the appointment, not from user-supplied companyId.
        // This prevents IDOR where a user passes an arbitrary companyId.
        Appointment appointment = appointmentRepository.findById(request.getAppointmentId())
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "Turno", request.getAppointmentId()));

        Company company = appointment.getCompany();
        if (company == null) {
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                    "Empresa del turno", request.getAppointmentId());
        }

        // R2-IDOR-02 fix (refactor 2026-04-27): si el caller es USER plano (no
        // tiene rol intra-empresa OWNER/SUPERVISOR/PROFESSIONAL en la company del turno),
        // entonces es el cliente final y debe ownear el appointment. Los OWNER/SUPERVISOR/
        // PROFESSIONAL pueden crear preferences en nombre de sus clientes (administrative
        // payments). Pre-refactor el chequeo era user.getRole() == UserRole.CLIENT, ahora
        // chequeamos negativamente: si NO tiene assignment intra-empresa en la company.
        // D2-cont-2 Bloque 2 (2026-04-28): bypass ADMIN ELIMINADO per Decisión CEO H#3
        // (ADMIN y USER disjuntos, sin bypass automático). Si ADMIN necesita crear
        // preference para support ops, debe hacerlo por endpoint admin dedicado (futuro)
        // — NO mezclar acá con el flow OWNER/USER normal.
        boolean isStaffInCompany =
                userCompanyContextService.hasRole(user, company, com.vinda.vinda.model.enums.UserRole.OWNER)
                || userCompanyContextService.hasRole(user, company, com.vinda.vinda.model.enums.UserRole.SUPERVISOR)
                || userCompanyContextService.hasRole(user, company, com.vinda.vinda.model.enums.UserRole.PROFESSIONAL);
        if (!isStaffInCompany) {
            validateClientOwnsAppointment(user, appointment);
        }

        PaymentPreferenceResponseDTO response = mercadoPagoPaymentService
                .createPreference(request.getAppointmentId(), company, publicWebBaseUrl);

        return ResponseEntity.ok(response);
    }

    /**
     * MercadoPago webhook receiver.
     *
     * MP sends POST notifications when payment status changes.
     * This endpoint is PUBLIC — authentication is done via HMAC-SHA256 signature verification
     * using the MP webhook secret (MP_WEBHOOK_SECRET env var).
     *
     * Responds with 200 OK immediately (MP retries on non-2xx responses).
     * Returns 401 if signature is invalid.
     *
     * POST /api/payments/webhook?topic=payment&id=12345678
     */
    // SEC-4: Explicitly override class-level auth — webhook is public (server-to-server via HMAC)
    @PreAuthorize("permitAll()")
    @PostMapping("/webhook")
    public ResponseEntity<Void> handleWebhook(
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) String id,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {

        // S-30: Verify MP webhook signature before processing
        String xSignature = request.getHeader("x-signature");
        String xRequestId = request.getHeader("x-request-id");

        // MP sends either query params or body depending on the notification type
        String resolvedTopic = topic;
        String resolvedId = id;

        if (resolvedTopic == null && body != null) {
            resolvedTopic = (String) body.get("type");
            Object dataObj = body.get("data");
            if (dataObj instanceof Map<?, ?> dataMap) {
                Object dataId = dataMap.get("id");
                if (dataId != null) resolvedId = dataId.toString();
            }
        }

        // Use resolvedId for signature verification (the payment ID in the manifest)
        if (!webhookVerifier.verify(xSignature, xRequestId, resolvedId)) {
            log.warn("MP webhook rejected: invalid signature. topic={}, id={}, x-request-id={}",
                     resolvedTopic, resolvedId, xRequestId);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        log.info("MP webhook received (signature OK): topic={}, id={}", resolvedTopic, resolvedId);

        if (resolvedTopic != null && resolvedId != null) {
            try {
                mercadoPagoPaymentService.processWebhook(resolvedTopic, resolvedId);
            } catch (org.springframework.dao.DataAccessException e) {
                // PENTEST-B06: Transient DB failure (lock timeout, connection error, etc.).
                // Return 500 → MP retries the webhook → payment status eventually updates correctly.
                // Without this, failed appointment status transitions are lost during DB outages.
                log.error("MP marketplace webhook handler DB error (will be retried by MP): {}", e.getMessage(), e);
                return ResponseEntity.status(500).build();
            } catch (Exception e) {
                // Permanent error (validation, business logic, entity not found).
                // Return 200 → MP does not retry → prevents infinite retry loops.
                // We log the error but accept the webhook as "processed" (even if processing failed).
                log.error("MP marketplace webhook handler permanent error: {}", e.getMessage(), e);
                return ResponseEntity.ok().build();
            }
        }

        return ResponseEntity.ok().build();
    }

    // ==================== Private helpers ====================

    /**
     * R2-IDOR-02: Verifies that the authenticated CLIENT is the client of the appointment.
     * Called only when role == CLIENT to prevent IDOR: a client paying for another client's appointment.
     */
    private void validateClientOwnsAppointment(UserAccount user, Appointment appointment) {
        if (appointment.getClient() == null) {
            // No client assigned — group appointment, allow any authenticated client to pay
            return;
        }

        ClientProfile userClient = clientProfileService.findByUserAccountOptional(user)
                .orElseThrow(() -> new UnauthorizedException("No tenés un perfil de cliente activo"));

        if (!appointment.getClient().getId().equals(userClient.getId())) {
            log.warn("Client {} attempted to create payment preference for appointment {} owned by client {}",
                    userClient.getId(), appointment.getId(), appointment.getClient().getId());
            throw new UnauthorizedException("Solo podés pagar tus propios turnos");
        }
    }

}
