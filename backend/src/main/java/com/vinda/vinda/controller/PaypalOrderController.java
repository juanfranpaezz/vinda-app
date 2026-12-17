package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.payment.paypal.CreatePaypalOrderRequestDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalCaptureResultDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalOrderDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalPublicConfigResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.PaypalPaymentService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints HTTP del flujo de checkout PayPal Smart Button para el consumer
 * (cliente final que paga).
 *
 * <p>PP-T7 / LF-7 plumbing 2026-05-17 — última pieza del flujo split end-to-end:
 * el frontend ahora puede arrancar createOrder y captureOrder server-side sin
 * importar credenciales PayPal al browser (Modelo 1 pass-through estricto).
 *
 * <p>Endpoints:
 * <ul>
 *   <li>POST {@code /api/paypal/orders} — crea una orden PayPal para un appointment.
 *       El service decide owner-vs-profesional según LF-7 split.</li>
 *   <li>POST {@code /api/paypal/orders/{paypalOrderId}/capture} — captura la orden
 *       después de que el cliente aprobó en el pop-up de PayPal.</li>
 * </ul>
 *
 * <p>Multi-tenant (R-04 + R2-IDOR-02): NO recibimos companyId en path/body —
 * lo derivamos del appointment. Si el caller NO es staff (owner/supervisor/professional)
 * de la company del turno, validamos que sea el cliente dueño del appointment.
 * Mismo patrón que {@link PaymentController#createPreference}.
 *
 * <p>Por qué un controller separado del webhook ({@link PaypalWebhookController}):
 * <ul>
 *   <li>Webhook es {@code permitAll()} (sin JWT, server-to-server de PayPal).
 *       Estos endpoints requieren {@code IS_AUTHENTICATED}. Separar = menos riesgo
 *       de confundir la disciplina de seguridad.</li>
 *   <li>El webhook controller usa raw body (preserva bytes para HMAC). Estos
 *       endpoints usan JSON parsing estándar — semánticamente distintos.</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/paypal/orders")
@RequiredArgsConstructor
// SEC-4: clase con @PreAuthorize default — cualquier endpoint nuevo requiere auth a menos
// que se override explícito. Para el flujo paypal NO existen endpoints públicos acá.
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class PaypalOrderController {

    private final PaypalPaymentService paypalPaymentService;
    private final AppointmentRepository appointmentRepository;
    private final UserAccountService userAccountService;
    private final UserCompanyContextService userCompanyContextService;
    private final ClientProfileService clientProfileService;
    private final SecurityUtils securityUtils;

    /**
     * POST /api/paypal/orders
     *
     * <p>Crea una orden PayPal para un appointment. El service resuelve internamente la
     * cuenta destinataria (owner para seña / profesional para saldo restante con split LF-7).
     *
     * <p>El frontend usa el {@code paypalOrderId} devuelto en el callback
     * {@code createOrder} del Smart Button JS SDK.
     */
    @PostMapping
    public ResponseEntity<PaypalOrderDTO> createOrder(@Valid @RequestBody CreatePaypalOrderRequestDTO request) {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);

        // R2-IDOR-02 / FIX-9: derivamos company DESDE el appointment, NO desde input del cliente.
        // Si pasáramos companyId en el body, un atacante podría crear órdenes contra otra empresa.
        Appointment appointment = appointmentRepository.findById(request.getAppointmentId())
                .orElseThrow(() -> new EntityNotFoundException("Turno", request.getAppointmentId()));

        Company company = appointment.getCompany();
        if (company == null) {
            // Defensa-en-profundidad: appointment huérfano (no debería ocurrir, foreign key NOT NULL).
            throw new EntityNotFoundException("Empresa del turno", request.getAppointmentId());
        }

        // Multi-tenant ownership check: staff de la company → siempre OK (pueden cobrar a clientes).
        // No-staff → debe ser el cliente del appointment. Mismo patrón que PaymentController.
        boolean isStaffInCompany =
                userCompanyContextService.hasRole(user, company, UserRole.OWNER)
                || userCompanyContextService.hasRole(user, company, UserRole.SUPERVISOR)
                || userCompanyContextService.hasRole(user, company, UserRole.PROFESSIONAL);
        if (!isStaffInCompany) {
            validateClientOwnsAppointment(user, appointment);
        }

        // Default seguro: si el frontend no manda isRemainingPayment, asumimos SEÑA (false).
        // Tradicionalmente todos los pagos pre-LF-7 eran "seña al owner" — preservar ese contrato.
        boolean isRemainingPayment = Boolean.TRUE.equals(request.getIsRemainingPayment());

        PaypalOrderDTO result = paypalPaymentService.createOrder(
                request.getAppointmentId(), company.getId(), isRemainingPayment);

        log.info("PayPal createOrder OK — appointmentId={} companyId={} isRemainingPayment={} paypalOrderId={}",
                request.getAppointmentId(), company.getId(), isRemainingPayment, result.getPaypalOrderId());

        return ResponseEntity.ok(result);
    }

    /**
     * POST /api/paypal/orders/{paypalOrderId}/capture
     *
     * <p>Captura la orden después de que el cliente la aprobó en PayPal. El frontend
     * invoca este endpoint desde el callback {@code onApprove} del Smart Button JS SDK.
     *
     * <p>El {@code paypalOrderId} viaja en el path porque es opaco e inmutable para el
     * cliente — facilita logs/observabilidad en proxies (vs body POST).
     */
    @PostMapping("/{paypalOrderId}/capture")
    public ResponseEntity<PaypalCaptureResultDTO> captureOrder(
            @PathVariable String paypalOrderId,
            @Valid @RequestBody CapturePaypalOrderRequest request) {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);

        // Multi-tenant: misma validación que createOrder. Sin esto, atacante podría capturar
        // órdenes ajenas pasando un appointmentId distinto al que creó la orden — IDOR clásico.
        Appointment appointment = appointmentRepository.findById(request.getAppointmentId())
                .orElseThrow(() -> new EntityNotFoundException("Turno", request.getAppointmentId()));

        Company company = appointment.getCompany();
        if (company == null) {
            throw new EntityNotFoundException("Empresa del turno", request.getAppointmentId());
        }

        // Defense-in-depth extra: el paypalOrderId del path DEBE matchear el persistido en el
        // appointment (set durante createOrder). Sin esto, podrían capturarse órdenes de OTROS
        // appointments engañando al validation de ownership (passing appointmentId=X que poseo,
        // con paypalOrderId=Y de la víctima). Match estricto cierra ese vector.
        if (appointment.getPaypalOrderId() == null
                || !appointment.getPaypalOrderId().equals(paypalOrderId)) {
            log.warn("PayPal captureOrder mismatch — appointmentId={} expected paypalOrderId={} got={}",
                    request.getAppointmentId(), appointment.getPaypalOrderId(), paypalOrderId);
            throw new UnauthorizedException("La orden no corresponde a este turno.");
        }

        boolean isStaffInCompany =
                userCompanyContextService.hasRole(user, company, UserRole.OWNER)
                || userCompanyContextService.hasRole(user, company, UserRole.SUPERVISOR)
                || userCompanyContextService.hasRole(user, company, UserRole.PROFESSIONAL);
        if (!isStaffInCompany) {
            validateClientOwnsAppointment(user, appointment);
        }

        PaypalCaptureResultDTO result = paypalPaymentService.captureOrder(paypalOrderId, request.getAppointmentId());

        log.info("PayPal captureOrder OK — appointmentId={} companyId={} paypalOrderId={} captureId={}",
                request.getAppointmentId(), company.getId(), paypalOrderId, result.getCaptureId());

        return ResponseEntity.ok(result);
    }

    /**
     * GET /api/paypal/orders/public-config?appointmentId={id}
     *
     * <p>LF-7 plumbing 2026-05-17 — pieza faltante post-creación de {@code PaypalSmartButton.jsx}:
     * el componente recibe {@code paypalPublicClientId} por prop; este endpoint entrega ese valor
     * resolviendo la company desde el appointment (mismo patrón anti-IDOR que createOrder/captureOrder).
     *
     * <p>Devuelve: {@code clientId} público + {@code currency} (USD hardcoded V1.0) + {@code mode} (LIVE/SANDBOX).
     *
     * <p>Multi-tenant: derivamos la company desde el {@code appointmentId} (NUNCA aceptamos
     * {@code companyId} del cliente — abriría IDOR). Si el caller NO es staff de la company del
     * turno, validamos ownership del cliente. Mismo guard que {@link #createOrder}.
     *
     * <p>Por qué el clientId NO se ofusca (a diferencia de {@code getPaypalStatus} del panel admin):
     * el SDK PayPal Smart Button serializa el client-id directo al query string del script
     * {@code paypal.com/sdk/js?client-id=X} — visible en DevTools del usuario por design. PayPal
     * documenta el client_id como PÚBLICO. El secret correspondiente (en {@code paypalClientSecretEncrypted})
     * jamás viaja al frontend. Confundir esto con un leak = falso positivo de seguridad.
     */
    // R-46: GET vs POST — operación idempotente de lectura pura. Cachear en CDN a futuro
    // sería seguro porque el clientId es público. POST con body sería over-engineering.
    @GetMapping("/public-config")
    public ResponseEntity<PaypalPublicConfigResponseDTO> getPublicConfig(
            @RequestParam Long appointmentId) {
        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);

        // R2-IDOR-02 / FIX-9: derivamos company DESDE el appointment, NO desde input cliente.
        // Si aceptáramos companyId por query, un atacante podría leer el clientId de cualquier
        // empresa pasando appointmentId que NO le pertenece → lo cruzaríamos con companyId ajeno.
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new EntityNotFoundException("Turno", appointmentId));

        Company company = appointment.getCompany();
        if (company == null) {
            // Defensa-en-profundidad: appointment huérfano (no debería ocurrir, FK NOT NULL).
            throw new EntityNotFoundException("Empresa del turno", appointmentId);
        }

        // Multi-tenant ownership check idéntico a createOrder/captureOrder — staff de la company
        // puede leer config (ej. para preview), cliente solo si es dueño del turno.
        boolean isStaffInCompany =
                userCompanyContextService.hasRole(user, company, UserRole.OWNER)
                || userCompanyContextService.hasRole(user, company, UserRole.SUPERVISOR)
                || userCompanyContextService.hasRole(user, company, UserRole.PROFESSIONAL);
        if (!isStaffInCompany) {
            validateClientOwnsAppointment(user, appointment);
        }

        // 400 BAD_REQUEST (vía InvalidEntityException) cuando la empresa no tiene PayPal configurado.
        // Por qué 400 y NO 404: el RECURSO (appointment) existe — lo que falta es la CONFIGURACIÓN
        // del flujo PayPal. 404 implicaría "no encontré tu turno" que sería engañoso. 400 le dice
        // al frontend "la request es válida pero el estado de la company impide responder".
        String clientId = company.getPaypalClientId();
        if (clientId == null || clientId.isBlank()) {
            throw new InvalidEntityException(
                    "Esta empresa no tiene PayPal configurado. Pedile al dueño que lo conecte desde su panel.");
        }

        String mode = company.getPaypalMode();
        if (mode == null || mode.isBlank()) {
            // Default seguro: el field tiene default "LIVE" en la entity, pero por si una company
            // legacy quedó con null en BD, devolvemos LIVE explícito en vez de null al frontend.
            mode = "LIVE";
        }

        // Currency hardcoded "USD" — PP-T0 confirmó ARS = HTTP 422 CURRENCY_NOT_SUPPORTED.
        // Lo devolvemos desde el backend (en vez de hardcodear en el frontend) para que cuando
        // V2 soporte multi-currency, un solo cambio aquí habilite el flujo completo.
        PaypalPublicConfigResponseDTO config = PaypalPublicConfigResponseDTO.builder()
                .clientId(clientId)
                .currency("USD")
                .mode(mode)
                .build();

        log.info("PayPal public-config OK — appointmentId={} companyId={} mode={}",
                appointmentId, company.getId(), mode);

        return ResponseEntity.ok(config);
    }

    // ==================== Private helpers ====================

    /**
     * R2-IDOR-02: verifica que el cliente autenticado sea el dueño del appointment.
     * Solo se invoca cuando el caller NO es staff de la company. Mismo helper que
     * {@link PaymentController#validateClientOwnsAppointment} — código duplicado a propósito
     * para no acoplar este controller al de MP (cambios futuros deben poder divergir).
     */
    private void validateClientOwnsAppointment(UserAccount user, Appointment appointment) {
        if (appointment.getClient() == null) {
            // Turno grupal sin cliente único → permitimos a cualquier autenticado pagar.
            // Mismo trade-off que MP. Si en el futuro hay turnos grupales con cobro individual
            // necesitaríamos un check más fino (consultar AppointmentClient).
            return;
        }
        ClientProfile userClient = clientProfileService.findByUserAccountOptional(user)
                .orElseThrow(() -> new UnauthorizedException("No tenés un perfil de cliente activo"));

        if (!appointment.getClient().getId().equals(userClient.getId())) {
            log.warn("Client {} attempted PayPal operation on appointment {} owned by client {}",
                    userClient.getId(), appointment.getId(), appointment.getClient().getId());
            throw new UnauthorizedException("Solo podés pagar tus propios turnos");
        }
    }

    /**
     * Request body de {@code POST /api/paypal/orders/{id}/capture}.
     *
     * <p>Body mínimo: solo el appointmentId — necesario porque el service captureOrder lo
     * usa para cargar credenciales (owner O profesional según LF-7 split). El paypalOrderId
     * viaja en el path para visibilidad en logs.
     *
     * <p>Inner static class para mantener el archivo cohesivo (1 controller = 1 archivo).
     * Si crece más complejo (3+ campos), mover a archivo propio.
     */
    @lombok.Data
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class CapturePaypalOrderRequest {
        @jakarta.validation.constraints.NotNull(message = "appointmentId es requerido")
        private Long appointmentId;
    }
}
