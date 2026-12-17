package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.InvalidPaypalCredentialsException;
import com.vinda.vinda.exception.PaypalConnectionException;
import com.vinda.vinda.model.dto.payment.paypal.PaypalAccountInfoDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalConnectRequestDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalStatusDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.PaypalPaymentService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Controller para que el owner conecte/desconecte/consulte su cuenta PayPal Business
 * desde el panel VINDA.
 *
 * D3 2026-05-10 — Modelo 1 pass-through, voto CEO Q6 V1.0 self-serve. Sigue el patrón de
 * MercadoPagoIntegrationController (mismo estilo, mismo nivel de seguridad).
 *
 * Endpoints (todos protegidos: solo OWNER):
 *   POST   /api/integrations/paypal/connect      → guarda credenciales PayPal del owner
 *   GET    /api/integrations/paypal/status       → consulta estado actual
 *   DELETE /api/integrations/paypal/disconnect   → limpia credenciales
 *
 * Multi-tenant (R-04): no recibimos companyId en el path/body — lo derivamos del JWT.
 * SecurityUtils.getCurrentOwnerCompany() resuelve la empresa del owner llamante y
 * activa el filtro tenant. Esto evita que un owner pueda manipular las credenciales
 * de otra empresa pasando un companyId arbitrario.
 *
 * Notas de seguridad:
 *   - PaypalConnectRequestDTO contiene el secret en texto plano. Nunca lo logueamos
 *     en este controller — solo "credenciales conectadas para companyId=X".
 *   - El service cifra antes de persistir; el converter JPA garantiza que la DB
 *     nunca ve texto plano del secret.
 *   - Errores de PayPal API se mapean a 400 (credenciales inválidas) o 503 (PayPal
 *     down) via @ExceptionHandler local.
 */
@Slf4j
@RestController
@RequestMapping("/api/integrations/paypal")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class PaypalIntegrationController {

    private final PaypalPaymentService paypalPaymentService;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    /**
     * Conecta la cuenta PayPal Business del owner. Recibe clientId + clientSecret + mode
     * y (opcionalmente) el webhookId. El service valida contra PayPal API antes de
     * persistir; si la validación falla, devolvemos 400 con mensaje user-facing castellano.
     *
     * POST /api/integrations/paypal/connect
     * Body: PaypalConnectRequestDTO (validado con @Valid)
     * Response: PaypalStatusDTO con el estado post-conexión (enabled=true, connected=true, etc).
     */
    @PostMapping("/connect")
    public ResponseEntity<PaypalStatusDTO> connect(@Valid @RequestBody PaypalConnectRequestDTO request) {
        // R-04: resolvemos la empresa SIEMPRE desde el JWT, nunca desde un parámetro del cliente.
        // Esto cierra el vector de tenant-confusion: un owner no puede modificar credenciales
        // de otra empresa pasando su companyId.
        Company company = securityUtils.getCurrentOwnerCompany();

        // CEO 2026-05-14: Webhook ID obligatorio siempre (no solo en LIVE).
        // Sin webhookId, PayPal no puede notificar a VINDA que un cliente pagó — los pagos
        // no quedan registrados automáticamente en ningún modo. Fail-closed explícito.
        // El frontend deshabilita el botón Conectar si falta alguno de los 3 campos,
        // pero esta validación backend evita bypass via curl/Postman.
        if (request.getPaypalWebhookId() == null || request.getPaypalWebhookId().isBlank()) {
            throw new InvalidPaypalCredentialsException(
                    "Completá los 3 campos antes de conectar: Client ID, Client Secret y Webhook ID. "
                    + "El Webhook ID se obtiene en el panel de PayPal Developer → tu app → Webhooks.");
        }

        // El service valida contra PayPal API antes de persistir. Si las credenciales
        // son malas, @ExceptionHandler abajo mapea a 400 + JSON con mensaje castellano.
        // Nunca logueamos el secret — solo el id de la empresa.
        PaypalStatusDTO status = paypalPaymentService.connectAccount(
                company.getId(),
                request.getPaypalClientId(),
                request.getPaypalClientSecret(),
                request.getPaypalMode(),
                request.getPaypalWebhookId()
        );

        log.info("PayPal connect OK for company {} (mode={})", company.getId(), request.getPaypalMode());
        return ResponseEntity.ok(status);
    }

    /**
     * Consulta el estado actual de la integración PayPal.
     * No llama a PayPal API — solo lee la entity Company y arma el DTO.
     *
     * GET /api/integrations/paypal/status
     */
    @GetMapping("/status")
    public ResponseEntity<PaypalStatusDTO> getStatus() {
        // R-04: empresa derivada del JWT.
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        Company company = userCompanyContextService.getOwnerCompany(user)
                .orElseThrow(() -> new IllegalStateException("El usuario no es dueño de ninguna empresa."));

        return ResponseEntity.ok(paypalPaymentService.getStatus(company));
    }

    /**
     * Desconecta la cuenta PayPal: limpia los 6 campos en Company y pone paypalEnabled=false.
     * Idempotente: si ya estaba desconectada, devuelve 204 igual.
     *
     * DELETE /api/integrations/paypal/disconnect
     */
    @DeleteMapping("/disconnect")
    public ResponseEntity<Void> disconnect() {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        Company company = userCompanyContextService.getOwnerCompany(user)
                .orElseThrow(() -> new IllegalStateException("El usuario no es dueño de ninguna empresa."));

        paypalPaymentService.disconnectAccount(company.getId());
        log.info("PayPal disconnect OK for company {}", company.getId());
        return ResponseEntity.noContent().build();
    }

    /**
     * Devuelve los datos de la cuenta PayPal vinculada al owner autenticado.
     *
     * Account-info feature (2026-05-12): el owner puede ver qué cuenta tiene conectada
     * para tener certeza visual de que la app apunta a la cuenta correcta.
     *
     * Plan B (sin llamada extra a PayPal API): los datos se leen de Company directamente.
     * La API /v1/identity/oauth2/userinfo con client_credentials devuelve datos de la APP,
     * no del MERCHANT Business — scopes incompatibles con Modelo 1 self-serve.
     * Ver Javadoc de PaypalPaymentService.getAccountInfo() para la documentación completa.
     *
     * GET /api/integrations/paypal/account-info
     * Response 200: PaypalAccountInfoDTO con clientIdMasked, merchantId, mode, webhookIdMasked
     * Response 422: si la empresa no tiene PayPal conectado (paypalEnabled=false o sin clientId)
     */
    @GetMapping("/account-info")
    public ResponseEntity<?> getAccountInfo() {
        // R-04: empresa derivada del JWT — nunca del request body.
        // Reutilizamos el mismo patrón que getStatus() para consistencia.
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        Company company = userCompanyContextService.getOwnerCompany(user)
                .orElseThrow(() -> new IllegalStateException("El usuario no es dueño de ninguna empresa."));

        try {
            PaypalAccountInfoDTO info = paypalPaymentService.getAccountInfo(company);
            return ResponseEntity.ok(info);
        } catch (IllegalStateException e) {
            // R-46: 422 Unprocessable Entity cuando no hay PayPal configurado.
            // 422 > 404 en este contexto: el recurso "company" existe, pero la sub-entidad
            // "paypal-integration" no está en estado procesable (falta la configuración).
            log.debug("PayPal account-info requested but not configured — companyId={}: {}",
                    company.getId(), e.getMessage());
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(Map.of(
                            "error", "paypal_not_configured",
                            "message", "No tenés una cuenta de PayPal conectada todavía."
                    ));
        }
    }

    // ==================== Local exception handlers ====================
    // R-46: handlers locales en vez de @ControllerAdvice global porque estos errores son
    // específicos del flujo de conexión PayPal — no aplican a otros controllers. Mantener
    // el mapping cerca del controller que los origina ayuda a leer la trazabilidad.

    /**
     * 400 Bad Request — credenciales PayPal inválidas (la API de PayPal respondió 401).
     * Mensaje user-facing en castellano para que el owner pueda corregir.
     */
    @ExceptionHandler(InvalidPaypalCredentialsException.class)
    public ResponseEntity<Map<String, String>> handleInvalidCredentials(InvalidPaypalCredentialsException e) {
        log.warn("PayPal credentials rejected by PayPal API: {}", e.getMessage());
        return ResponseEntity.badRequest()
                .body(Map.of("error", "invalid_credentials", "message", e.getMessage()));
    }

    /**
     * 503 Service Unavailable — la API de PayPal no respondió o devolvió 5xx/timeout.
     * Le pedimos al owner que reintente en unos minutos.
     */
    @ExceptionHandler(PaypalConnectionException.class)
    public ResponseEntity<Map<String, String>> handleConnectionError(PaypalConnectionException e) {
        log.warn("PayPal API unreachable during connect: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "paypal_unavailable", "message", e.getMessage()));
    }
}
