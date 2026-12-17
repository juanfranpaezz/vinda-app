package com.vinda.vinda.paypal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidPaypalCredentialsException;
import com.vinda.vinda.exception.PaypalAuthException;
import com.vinda.vinda.exception.PaypalConnectionException;
import com.vinda.vinda.exception.PaypalRetriableException;
import com.vinda.vinda.model.dto.payment.paypal.PaypalCaptureResultDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalOrderDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalStatusDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.ServicePrice;
import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.PaypalPayoutLogRepository;
import com.vinda.vinda.repository.PaypalUnverifiableWebhookRepository;
import com.vinda.vinda.repository.PaypalWebhookEventLogRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.PaypalProfessionalSplitService;
import com.vinda.vinda.service.PaypalProfessionalSplitService.PaypalCredentials;
import com.vinda.vinda.service.impl.PaypalPaymentServiceImpl;
import com.vinda.vinda.service.paypal.PaypalApiClient;
import com.vinda.vinda.service.paypal.PaypalWebhookVerifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * PP-T3 2026-05-06 — Unit/integration tests for PaypalPaymentServiceImpl.
 *
 * Strategy: WireMock mocks the PayPal HTTP API on a random port.
 * The real PaypalApiClient + RestTemplate are used (NOT mocked) — this tests the HTTP layer.
 * AppointmentRepository + CompanyRepository are Mockito mocks — no DB needed.
 *
 * This tests:
 *   - createOrder happy path → 201 + paypalOrderId + approveUrl
 *   - captureOrder happy path → 200 + captureId + status COMPLETED
 *   - captureOrder duplicate → 422 ORDER_ALREADY_CAPTURED → idempotency: returns existing data
 *   - HTTP 401 → PaypalAuthException propagated
 *   - HTTP 503 (retriable) → PaypalRetriableException propagated
 *   - processWebhookEvent PAYMENT.CAPTURE.COMPLETED → appointment APPROVED
 *   - processWebhookEvent merchant_id mismatch → appointment NOT updated (anti-IDOR)
 *   - processWebhookEvent REFUNDED → appointment REFUNDED
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PaypalPaymentServiceImpl — PP-T3 unit tests")
class PaypalPaymentServiceImplTest {

    // WireMock server for PayPal API
    private WireMockServer wireMockServer;
    private String paypalBaseUrl;

    // Real HTTP components (not mocked)
    private PaypalApiClient paypalApiClient;
    private PaypalWebhookVerifier webhookVerifier;

    // Mocked persistence layer
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private CompanyRepository companyRepository;
    // LF-7 2026-05-16: split service mockeado — los tests existentes lo configuran a empty()
    // (sin split) para mantener el comportamiento histórico. Los tests LF-7 lo configuran a
    // un Optional<PaypalCredentials> con credenciales del profesional para verificar el split.
    @Mock
    private PaypalProfessionalSplitService paypalProfessionalSplitService;
    // 2026-05-17 plumbing tests: captureOrder + processWebhookEvent ahora cargan el
    // ProfessionalProfile cuando Appointment.paypalPayoutProfessionalId != null.
    // Los tests existentes (no usan split) lo dejan unstub (no se invoca).
    @Mock
    private ProfessionalProfileRepository professionalProfileRepository;

    // CR-01 fix (2026-05-17): dedup ledger keyed by PAYPAL-TRANSMISSION-ID. Most tests no
    // necesitan stubbearlo (lenient para que saveAndFlush() devuelva la misma entity y no
    // explote la rama happy). Los tests específicos CR-01 sí lo stubbean para validar
    // DataIntegrityViolationException en el segundo retry.
    @Mock
    private PaypalWebhookEventLogRepository paypalWebhookEventLogRepository;

    // CR-02 fix (2026-05-17): audit ledger inmutable de payouts. Los webhook tests existentes
    // ahora verifican que el row se escribió correctamente.
    @Mock
    private PaypalPayoutLogRepository paypalPayoutLogRepository;

    // CR-04 fix (2026-05-17): persistencia de webhooks no verificables. Test LF-7-W08 ahora
    // valida que la fila se persiste antes del fail-closed (no descarte silencioso).
    @Mock
    private PaypalUnverifiableWebhookRepository paypalUnverifiableWebhookRepository;

    // System under test
    private PaypalPaymentServiceImpl service;

    private ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        // Start WireMock on a random port — isolates tests from real PayPal API
        wireMockServer = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        wireMockServer.start();
        WireMock.configureFor("localhost", wireMockServer.port());
        paypalBaseUrl = "http://localhost:" + wireMockServer.port();

        // Build RestTemplate with short timeouts for tests
        RestTemplate restTemplate = new RestTemplateBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .readTimeout(Duration.ofSeconds(3))
                .build();

        paypalApiClient = new PaypalApiClient(restTemplate, objectMapper);
        // PP-T4: PaypalWebhookVerifier now requires PaypalApiClient (real verify call to PayPal)
        webhookVerifier = new PaypalWebhookVerifier(paypalApiClient);

        service = new PaypalPaymentServiceImpl(
                appointmentRepository, companyRepository, paypalApiClient, webhookVerifier,
                paypalProfessionalSplitService, professionalProfileRepository,
                // 2026-05-17 CR-01/02/04: 3 nuevos repos para webhook dedup, payout audit y
                // unverifiable webhook persistence.
                paypalWebhookEventLogRepository, paypalPayoutLogRepository,
                paypalUnverifiableWebhookRepository);

        // Inject both base URLs to point at WireMock
        // Sandbox is used for SANDBOX companies, live for LIVE companies
        ReflectionTestUtils.setField(service, "paypalLiveBaseUrl", paypalBaseUrl);
        ReflectionTestUtils.setField(service, "paypalSandboxBaseUrl", paypalBaseUrl);
    }

    @AfterEach
    void tearDown() {
        wireMockServer.stop();
    }

    // ==================== Test fixture helpers ====================

    private Company buildCompany(Long id, String mode) {
        return Company.builder()
                .id(id)
                .name("Clinica Test " + id)
                .paypalEnabled(true)
                .paypalClientId("AeA1QIZXiflr1_-r0U2q0G3HTestClientId12345678901234567890123456789012345678901234")
                // paypalClientSecretEncrypted: in tests, EncryptedStringConverter is not in context.
                // The @Convert annotation runs at JPA level (not applicable in unit tests).
                // We store plaintext in the field — PaypalApiClient receives it decrypted.
                .paypalClientSecretEncrypted("TestClientSecretPlaintext1234567890")
                .paypalMode(mode)
                // PP-T4: webhook_id required for signature verification (Company.paypalWebhookId)
                .paypalWebhookId(TEST_WEBHOOK_ID)
                .build();
    }

    private Appointment buildAppointment(Long id, Company company) {
        // Service ya no tiene price flat; usa ServicePrice 1:N (Q8=B, 2026-05-10).
        // PayPal (Laura) cobra en USD — getPriceFor("USD") en el impl.
        Service svc = Service.builder()
                .id(1L)
                .build();
        ServicePrice usdPrice = new ServicePrice();
        usdPrice.setService(svc);
        usdPrice.setCurrency("USD");
        usdPrice.setAmount(new BigDecimal("10.00"));
        usdPrice.setActive(true);
        svc.getPrices().add(usdPrice);

        return Appointment.builder()
                .id(id)
                .company(company)
                .service(svc)
                .date(LocalDate.now().plusDays(1))
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(11, 0))
                .build();
    }

    // PP-T4: standard transmission headers for webhook tests (valid PayPal format)
    private static final String TEST_AUTH_ALGO      = "SHA256withRSA";
    private static final String TEST_CERT_URL       = "https://api.paypal.com/v1/notifications/certs/CERT-360caa42-fca2a594-1d93a270";
    private static final String TEST_TRANSMISSION_ID   = "4cdba910-cb60-11e8-aef4-4b8bab23cc94";
    private static final String TEST_TRANSMISSION_SIG  = "FakeBase64SignatureForTests==";
    private static final String TEST_TRANSMISSION_TIME = "2026-05-06T12:00:00Z";
    private static final String TEST_WEBHOOK_ID        = "5YU60989W12345678";

    private void stubTokenEndpoint(int status, String body) {
        wireMockServer.stubFor(post(urlEqualTo("/v1/oauth2/token"))
                .willReturn(aResponse()
                        .withStatus(status)
                        .withHeader("Content-Type", "application/json")
                        .withBody(body)));
    }

    private String validTokenBody() {
        return """
                {
                  "access_token": "TestAccessToken1234567890",
                  "token_type": "Bearer",
                  "expires_in": 32400
                }
                """;
    }

    /**
     * Stubs the PayPal verify-webhook-signature endpoint to return SUCCESS.
     * Required for all webhook tests since PP-T4 real verify is now called.
     */
    private void stubVerifySignatureSuccess() {
        wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"verification_status\":\"SUCCESS\"}")));
    }

    /**
     * Calls processWebhookEvent with PP-T4 signature (6 extra params).
     * Tests that need to verify business logic use this helper to avoid boilerplate.
     * Token + verify stubs must already be configured before calling this.
     */
    private void processWebhookWithValidSig(String eventType, com.fasterxml.jackson.databind.JsonNode payloadNode, String rawPayload) {
        service.processWebhookEvent(
                eventType, payloadNode, rawPayload,
                TEST_AUTH_ALGO, TEST_CERT_URL,
                TEST_TRANSMISSION_ID, TEST_TRANSMISSION_SIG, TEST_TRANSMISSION_TIME);
    }

    // ==================== createOrder ====================

    @Nested
    @DisplayName("createOrder")
    class CreateOrderTests {

        @Test
        @DisplayName("PP-T3-C01: happy path → returns paypalOrderId + approveUrl")
        void createOrder_happyPath() {
            // Arrange
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);

            stubTokenEndpoint(200, validTokenBody());

            // PayPal POST /v2/checkout/orders → 201 CREATED
            wireMockServer.stubFor(post(urlEqualTo("/v2/checkout/orders"))
                    .willReturn(aResponse()
                            .withStatus(201)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {
                                      "id": "1AB23456CD789012E",
                                      "status": "CREATED",
                                      "links": [
                                        {"rel":"self","href":"%s/v2/checkout/orders/1AB23456CD789012E","method":"GET"},
                                        {"rel":"approve","href":"https://www.sandbox.paypal.com/checkoutnow?token=1AB23456CD789012E","method":"GET"},
                                        {"rel":"update","href":"%s/v2/checkout/orders/1AB23456CD789012E","method":"PATCH"},
                                        {"rel":"capture","href":"%s/v2/checkout/orders/1AB23456CD789012E/capture","method":"POST"}
                                      ]
                                    }
                                    """.formatted(paypalBaseUrl, paypalBaseUrl, paypalBaseUrl))));

            // Act
            PaypalOrderDTO result = service.createOrder(100L, 1L);

            // Assert
            assertThat(result.getPaypalOrderId()).isEqualTo("1AB23456CD789012E");
            assertThat(result.getApproveUrl()).contains("checkoutnow?token=1AB23456CD789012E");
            assertThat(result.getStatus()).isEqualTo("CREATED");

            // Verify appointment was updated with paypalOrderId
            verify(appointmentRepository).save(argThat(apt ->
                    "1AB23456CD789012E".equals(apt.getPaypalOrderId())));
        }

        @Test
        @DisplayName("PP-T3-C02: paypalEnabled=false → IllegalStateException")
        void createOrder_paypalDisabled() {
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalEnabled(false);

            Appointment appointment = buildAppointment(100L, company);
            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));

            assertThatThrownBy(() -> service.createOrder(100L, 1L))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("PayPal no está habilitado");
        }

        @Test
        @DisplayName("PP-T3-C03: PayPal returns 401 on token request → PaypalAuthException")
        void createOrder_tokenEndpoint401() {
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));

            // Stub 401 on token endpoint
            wireMockServer.stubFor(post(urlEqualTo("/v1/oauth2/token"))
                    .willReturn(aResponse()
                            .withStatus(401)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {"error":"invalid_client","error_description":"Client Authentication failed"}
                                    """)));

            assertThatThrownBy(() -> service.createOrder(100L, 1L))
                    .isInstanceOf(PaypalAuthException.class)
                    .hasMessageContaining("401");
        }

        @Test
        @DisplayName("PP-T3-C04: PayPal returns 503 on createOrder → PaypalRetriableException")
        void createOrder_paypalApiUnavailable() {
            Company company = buildCompany(1L, "SANDBOX");
            Appointment appointment = buildAppointment(100L, company);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            stubTokenEndpoint(200, validTokenBody());

            // Stub 503 on orders endpoint
            wireMockServer.stubFor(post(urlEqualTo("/v2/checkout/orders"))
                    .willReturn(aResponse()
                            .withStatus(503)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {"name":"SERVICE_UNAVAILABLE","message":"PayPal is unavailable"}
                                    """)));

            assertThatThrownBy(() -> service.createOrder(100L, 1L))
                    .isInstanceOf(PaypalRetriableException.class);
        }

        @Test
        @DisplayName("PP-T3-C05: company mismatch → SecurityException")
        void createOrder_companyMismatch() {
            Company company = buildCompany(99L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));

            // Request with companyId=1 but appointment belongs to company 99
            assertThatThrownBy(() -> service.createOrder(100L, 1L))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("no pertenece a la empresa");
        }

        // ==================== LF-7 Split (2026-05-16, Q1=A invertido + Q3=B) ====================

        /**
         * Helper: stub estándar para PayPal /v2/checkout/orders → 201 CREATED con orderId fijo.
         * Reusado por los 4 tests LF-7 para no duplicar el JSON literal.
         */
        private void stubCreateOrderEndpoint(String paypalOrderId) {
            wireMockServer.stubFor(post(urlEqualTo("/v2/checkout/orders"))
                    .willReturn(aResponse()
                            .withStatus(201)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {
                                      "id": "%s",
                                      "status": "CREATED",
                                      "links": [
                                        {"rel":"approve","href":"https://www.sandbox.paypal.com/checkoutnow?token=%s","method":"GET"}
                                      ]
                                    }
                                    """.formatted(paypalOrderId, paypalOrderId))));
        }

        @Test
        @DisplayName("LF-7-C06: split inactivo (isRemainingPayment=true, service empty) → owner cobra, payoutProfessionalId NULL")
        void createOrder_remaining_splitDisabled_ownerCharges() {
            // Caso: split apagado globalmente → resolveCredentialsForRemainingPayment retorna empty
            // → fallback owner. Verifica que el método sigue funcionando bajo Camino A.
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);
            // Split service retorna empty — equivale a "split off / camino A / Q2=A bypass".
            // El service real maneja todos esos casos; acá solo verificamos el FALLBACK transparente.
            when(paypalProfessionalSplitService.resolveCredentialsForRemainingPayment(any(), any()))
                    .thenReturn(Optional.empty());

            stubTokenEndpoint(200, validTokenBody());
            stubCreateOrderEndpoint("ORDER-OWNER-RESTO");

            // Act — pasamos isRemainingPayment=true pero split está apagado
            PaypalOrderDTO result = service.createOrder(100L, 1L, true);

            // Assert: orden creada OK
            assertThat(result.getPaypalOrderId()).isEqualTo("ORDER-OWNER-RESTO");

            // Assert: payoutProfessionalId quedó NULL en el Appointment → audit "cobró owner"
            verify(appointmentRepository).save(argThat(apt ->
                    "ORDER-OWNER-RESTO".equals(apt.getPaypalOrderId())
                            && apt.getPaypalPayoutProfessionalId() == null));
        }

        @Test
        @DisplayName("LF-7-C07: seña (isRemainingPayment=false) → split service NUNCA invocado, owner cobra")
        void createOrder_deposit_neverInvokesSplit() {
            // Caso: aunque el split global esté activo, la SEÑA siempre va al owner.
            // Verifica el contrato semántico "la seña pertenece al negocio (owner)".
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);

            stubTokenEndpoint(200, validTokenBody());
            stubCreateOrderEndpoint("ORDER-DEPOSIT-OWNER");

            // Act — seña: isRemainingPayment=false (también vale el método overload de 2 args)
            PaypalOrderDTO result = service.createOrder(100L, 1L, false);

            // Assert: orden creada OK
            assertThat(result.getPaypalOrderId()).isEqualTo("ORDER-DEPOSIT-OWNER");

            // CRÍTICO: el split service NO debe haber sido invocado en ningún caso para seña.
            // Esto preserva el modelo Laura "la seña al dueño, sin pasar por la lógica de split".
            verify(paypalProfessionalSplitService, never())
                    .resolveCredentialsForRemainingPayment(any(), any());

            // payoutProfessionalId NULL → audit "cobró owner"
            verify(appointmentRepository).save(argThat(apt ->
                    apt.getPaypalPayoutProfessionalId() == null));
        }

        @Test
        @DisplayName("LF-7-C08: split activo (remaining + creds profesional) → profesional cobra, payoutProfessionalId seteado")
        void createOrder_remaining_splitActive_professionalCharges() {
            // Caso feliz LF-7: split activo + profesional ≠ owner + credenciales válidas →
            // resolveCredentialsForRemainingPayment retorna las credenciales del profesional →
            // el access token se obtiene CON las credenciales del profesional →
            // PayPal crea la orden contra la CUENTA del profesional →
            // Appointment.paypalPayoutProfessionalId = 77 (audit trail).
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);

            // El profesional asignado en el Appointment es opcional para este test — el split service
            // está mockeado, así que decidimos su output sin importar el estado real del Appointment.
            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);

            // Stub split service: retorna credenciales del profesional 77 en modo SANDBOX
            // (válido como caso real: profesional en sandbox aunque owner esté en LIVE).
            PaypalCredentials professionalCreds = new PaypalCredentials(
                    "ProfClientId123456789012345678901234567890",
                    "ProfSecretPlaintext123456789012345678901234",
                    "SANDBOX",
                    77L);
            when(paypalProfessionalSplitService.resolveCredentialsForRemainingPayment(any(), any()))
                    .thenReturn(Optional.of(professionalCreds));

            stubTokenEndpoint(200, validTokenBody());
            stubCreateOrderEndpoint("ORDER-PROF-77");

            // Act
            PaypalOrderDTO result = service.createOrder(100L, 1L, true);

            // Assert: orden creada OK
            assertThat(result.getPaypalOrderId()).isEqualTo("ORDER-PROF-77");

            // Audit trail: payoutProfessionalId == 77 — dashboard "Mis cobros" del profesional
            // podrá filtrar por este campo para mostrar los cobros que recibió.
            verify(appointmentRepository).save(argThat(apt ->
                    "ORDER-PROF-77".equals(apt.getPaypalOrderId())
                            && Long.valueOf(77L).equals(apt.getPaypalPayoutProfessionalId())));

            // Split service fue invocado exactamente una vez para resolver las credenciales
            verify(paypalProfessionalSplitService, times(1))
                    .resolveCredentialsForRemainingPayment(any(), any());
        }

        @Test
        @DisplayName("LF-7-C09: paypalSplitActive=false (service empty) → fallback owner, payoutProfessionalId NULL")
        void createOrder_remaining_professionalSplitInactive_fallbackOwner() {
            // Caso fallback: el split global está prendido y el profesional existe, pero el
            // owner NO activó split para ese profesional (paypalSplitActive=false en su entity).
            // El service retorna empty → fallback transparente al owner. NO es un error,
            // es el comportamiento esperado del Camino A granular por profesional.
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);
            // El split service ya implementa la guarda paypalSplitActive=false → empty.
            // En este test mockeamos directamente el output empty para aislar la verificación
            // del FALLBACK del service de orquestación.
            when(paypalProfessionalSplitService.resolveCredentialsForRemainingPayment(any(), any()))
                    .thenReturn(Optional.empty());

            stubTokenEndpoint(200, validTokenBody());
            stubCreateOrderEndpoint("ORDER-FALLBACK-OWNER");

            // Act
            PaypalOrderDTO result = service.createOrder(100L, 1L, true);

            // Assert: orden creada OK contra cuenta del owner
            assertThat(result.getPaypalOrderId()).isEqualTo("ORDER-FALLBACK-OWNER");

            // CRÍTICO: payoutProfessionalId DEBE ser NULL — sino, el audit trail miente diciendo
            // que el profesional cobró cuando en realidad fue el owner (Camino A fallback).
            verify(appointmentRepository).save(argThat(apt ->
                    apt.getPaypalPayoutProfessionalId() == null));

            // Split service fue invocado (es saldo restante) pero retornó empty
            verify(paypalProfessionalSplitService, times(1))
                    .resolveCredentialsForRemainingPayment(any(), any());
        }
    }

    // ==================== captureOrder ====================

    @Nested
    @DisplayName("captureOrder")
    class CaptureOrderTests {

        @Test
        @DisplayName("PP-T3-CA01: happy path → COMPLETED, appointment set PENDING")
        void captureOrder_happyPath() {
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("1AB23456CD789012E");

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);

            stubTokenEndpoint(200, validTokenBody());

            // PayPal POST /v2/checkout/orders/{id}/capture → 201 COMPLETED
            wireMockServer.stubFor(post(urlPathEqualTo("/v2/checkout/orders/1AB23456CD789012E/capture"))
                    .willReturn(aResponse()
                            .withStatus(201)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {
                                      "id": "1AB23456CD789012E",
                                      "status": "COMPLETED",
                                      "payer": {
                                        "email_address": "buyer@test.com"
                                      },
                                      "purchase_units": [{
                                        "payments": {
                                          "captures": [{
                                            "id": "2GG279541U471931P",
                                            "status": "COMPLETED",
                                            "amount": {
                                              "currency_code": "USD",
                                              "value": "10.00"
                                            }
                                          }]
                                        }
                                      }]
                                    }
                                    """)));

            // Act
            PaypalCaptureResultDTO result = service.captureOrder("1AB23456CD789012E", 100L);

            // Assert
            assertThat(result.getCaptureId()).isEqualTo("2GG279541U471931P");
            assertThat(result.getStatus()).isEqualTo("COMPLETED");
            assertThat(result.getPayerEmail()).isEqualTo("buyer@test.com");
            assertThat(result.getAmountCaptured()).contains("USD").contains("10.00");

            // Appointment should be PENDING (webhook confirms APPROVED)
            verify(appointmentRepository).save(argThat(apt ->
                    apt.getPaypalPaymentStatus() == OnlinePaymentStatus.PENDING
                            && "2GG279541U471931P".equals(apt.getPaypalCaptureId())
                            && "buyer@test.com".equals(apt.getPaypalPayerEmail())));
        }

        @Test
        @DisplayName("PP-T3-CA02: 422 ORDER_ALREADY_CAPTURED → idempotency, no exception")
        void captureOrder_duplicateCaptureIdempotent() {
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("PP-ORDER-123");

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);

            stubTokenEndpoint(200, validTokenBody());

            // 422 ORDER_ALREADY_CAPTURED — PayPal idempotency
            wireMockServer.stubFor(post(urlPathEqualTo("/v2/checkout/orders/PP-ORDER-123/capture"))
                    .willReturn(aResponse()
                            .withStatus(422)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {
                                      "name": "UNPROCESSABLE_ENTITY",
                                      "details": [{"issue":"ORDER_ALREADY_CAPTURED"}],
                                      "message": "The order has already been captured",
                                      "purchase_units": [{
                                        "payments": {
                                          "captures": [{
                                            "id": "EXISTING-CAPTURE-ID",
                                            "status": "COMPLETED"
                                          }]
                                        }
                                      }]
                                    }
                                    """)));

            // Act — should NOT throw (idempotent behavior)
            PaypalCaptureResultDTO result = service.captureOrder("PP-ORDER-123", 100L);

            // Should return something — even if parsing the 422 body gives null captureId
            // The key assertion is that no exception was thrown
            assertThat(result).isNotNull();
        }

        @Test
        @DisplayName("PP-T3-CA03: already APPROVED (idempotency at service level) → no PayPal call")
        void captureOrder_alreadyApproved_noDuplicatePaypalCall() {
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("PP-ORDER-999");
            appointment.setPaypalCaptureId("EXISTING-CAPTURE-999");
            appointment.setPaypalPaymentStatus(OnlinePaymentStatus.APPROVED);
            appointment.setPaypalPayerEmail("existing@test.com");

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));

            // Act
            PaypalCaptureResultDTO result = service.captureOrder("PP-ORDER-999", 100L);

            // Assert: returns existing data WITHOUT calling PayPal API
            assertThat(result.getCaptureId()).isEqualTo("EXISTING-CAPTURE-999");
            assertThat(result.getStatus()).isEqualTo("COMPLETED");
            assertThat(result.getPayerEmail()).isEqualTo("existing@test.com");

            // No HTTP calls should have been made (WireMock would fail on unexpected calls)
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        @DisplayName("PP-T3-CA04: token 401 on capture → PaypalAuthException")
        void captureOrder_tokenExpired_401() {
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("PP-ORDER-401");

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));

            // Stub 401 on token endpoint (credentials expired between createOrder and capture)
            wireMockServer.stubFor(post(urlEqualTo("/v1/oauth2/token"))
                    .willReturn(aResponse()
                            .withStatus(401)
                            .withBody("""
                                    {"error":"invalid_client"}
                                    """)));

            assertThatThrownBy(() -> service.captureOrder("PP-ORDER-401", 100L))
                    .isInstanceOf(PaypalAuthException.class);
        }

        // ==================== LF-7 plumbing 2026-05-17: captureOrder con split ====================

        @Test
        @DisplayName("LF-7-CA05: paypalPayoutProfessionalId=null → credenciales owner (sin cargar profesional)")
        void captureOrder_noSplit_usesOwnerCredentials() {
            // Caso default: la orden fue creada por el owner (seña O fallback). Validamos que el
            // capture NO toca el ProfessionalProfileRepository — usa credenciales del owner directo.
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-OWNER-CAPTURE");
            // Audit trail explícito: NULL = owner cobró → capture con credenciales del owner.
            appointment.setPaypalPayoutProfessionalId(null);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);

            stubTokenEndpoint(200, validTokenBody());
            wireMockServer.stubFor(post(urlPathEqualTo("/v2/checkout/orders/ORDER-OWNER-CAPTURE/capture"))
                    .willReturn(aResponse()
                            .withStatus(201)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {
                                      "id": "ORDER-OWNER-CAPTURE",
                                      "status": "COMPLETED",
                                      "payer": {"email_address": "buyer@test.com"},
                                      "purchase_units": [{
                                        "payments": {
                                          "captures": [{
                                            "id": "CAPTURE-OWNER",
                                            "status": "COMPLETED",
                                            "amount": {"currency_code": "USD", "value": "10.00"}
                                          }]
                                        }
                                      }]
                                    }
                                    """)));

            // Act
            PaypalCaptureResultDTO result = service.captureOrder("ORDER-OWNER-CAPTURE", 100L);

            // Assert: captura OK
            assertThat(result.getCaptureId()).isEqualTo("CAPTURE-OWNER");
            assertThat(result.getStatus()).isEqualTo("COMPLETED");

            // CRÍTICO: el ProfessionalProfileRepository NUNCA se invocó. Si se invocara con NPE
            // sería evidencia de que el split path se activó sin payoutProfessionalId — bug grave.
            verify(professionalProfileRepository, never()).findById(any());
        }

        @Test
        @DisplayName("LF-7-CA06: paypalPayoutProfessionalId=77 → carga profesional, captura con SUS credenciales")
        void captureOrder_splitActive_usesProfessionalCredentials() {
            // Caso clave LF-7 plumbing: la orden vive en la cuenta del profesional. Si captureOrder
            // usara credenciales del owner, PayPal devolvería 401 (token bearer no matchea merchant
            // del order). Verificamos que el repo del profesional se invoca + las credenciales
            // bajan a getAccessToken vía el helper resolveCredentialsForCapture.
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-PROF-77-CAP");
            appointment.setPaypalPayoutProfessionalId(77L);

            // Mock professional: tiene credenciales válidas. paypalMode SANDBOX para verificar
            // que resolveBaseUrl respeta el modo del profesional (no del owner).
            ProfessionalProfile prof = new ProfessionalProfile();
            prof.setId(77L);
            prof.setPaypalClientId("ProfClient77_AeA1QIZXiflr1_-r0U2q0G3HTestClientId123456789012345");
            prof.setPaypalClientSecretEncrypted("ProfSecret77_Plaintext1234567890");
            prof.setPaypalMode("SANDBOX");

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);
            when(professionalProfileRepository.findById(77L)).thenReturn(Optional.of(prof));

            stubTokenEndpoint(200, validTokenBody());
            wireMockServer.stubFor(post(urlPathEqualTo("/v2/checkout/orders/ORDER-PROF-77-CAP/capture"))
                    .willReturn(aResponse()
                            .withStatus(201)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {
                                      "id": "ORDER-PROF-77-CAP",
                                      "status": "COMPLETED",
                                      "payer": {"email_address": "buyer-split@test.com"},
                                      "purchase_units": [{
                                        "payments": {
                                          "captures": [{
                                            "id": "CAPTURE-PROF-77",
                                            "status": "COMPLETED",
                                            "amount": {"currency_code": "USD", "value": "50.00"}
                                          }]
                                        }
                                      }]
                                    }
                                    """)));

            // Act
            PaypalCaptureResultDTO result = service.captureOrder("ORDER-PROF-77-CAP", 100L);

            // Assert: captura OK con captureId del profesional
            assertThat(result.getCaptureId()).isEqualTo("CAPTURE-PROF-77");
            assertThat(result.getPayerEmail()).isEqualTo("buyer-split@test.com");

            // CRÍTICO: profesional fue cargado exactamente 1 vez. Si vemos 0 invocaciones, el split
            // bypass está roto y el capture usaría credenciales del owner (401 PayPal en prod).
            verify(professionalProfileRepository, times(1)).findById(77L);

            // El token endpoint fue invocado con las credenciales del profesional (Basic auth).
            // WireMock no expone fácil el Basic header decoded, pero verificamos que se llamó.
            wireMockServer.verify(1, postRequestedFor(urlEqualTo("/v1/oauth2/token")));
        }

        @Test
        @DisplayName("LF-7-CA07: paypalPayoutProfessionalId=88 pero profesional sin credenciales → IllegalStateException")
        void captureOrder_splitActive_professionalLostCredentials_throwsExplicit() {
            // Caso degenerado pero posible: owner desconectó PayPal del profesional entre
            // createOrder y captureOrder. La orden vive en la cuenta del profesional, pero ya no
            // podemos autenticarnos contra ella → fail-fast con mensaje accionable, NO caer al
            // owner (PayPal devolvería 404 ORDER_NOT_FOUND con credenciales del owner).
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-PROF-88-LOST");
            appointment.setPaypalPayoutProfessionalId(88L);

            ProfessionalProfile profSinCreds = new ProfessionalProfile();
            profSinCreds.setId(88L);
            profSinCreds.setPaypalClientId(null);  // desconectado
            profSinCreds.setPaypalClientSecretEncrypted(null);

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(professionalProfileRepository.findById(88L)).thenReturn(Optional.of(profSinCreds));

            // Act + Assert: tira IllegalStateException con mensaje en castellano accionable
            assertThatThrownBy(() -> service.captureOrder("ORDER-PROF-88-LOST", 100L))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Profesional 88")
                    .hasMessageContaining("credenciales");
        }
    }

    // ==================== processWebhookEvent ====================

    @Nested
    @DisplayName("processWebhookEvent")
    class WebhookTests {

        private static final String PAYMENT_CAPTURE_COMPLETED = "PAYMENT.CAPTURE.COMPLETED";
        private static final String PAYMENT_CAPTURE_REFUNDED  = "PAYMENT.CAPTURE.REFUNDED";
        private static final String PAYMENT_CAPTURE_DENIED    = "PAYMENT.CAPTURE.DENIED";

        private String buildWebhookPayload(String merchantId, String captureId, String orderId) {
            // PayPal PAYMENT.CAPTURE.COMPLETED structure:
            //   resource = the CAPTURE object (resource.id = captureId, NOT orderId)
            //   supplementary_data.related_ids.order_id = the orderId for reconciliation
            //   resource.purchase_units[0].payee.merchant_id = merchant ID for anti-IDOR
            return """
                    {
                      "event_type": "%s",
                      "resource": {
                        "id": "%s",
                        "status": "COMPLETED",
                        "payer": {"email_address": "payer@test.com"},
                        "purchase_units": [{
                          "payee": {"merchant_id": "%s"},
                          "payments": {
                            "captures": [{
                              "id": "%s",
                              "status": "COMPLETED"
                            }]
                          },
                          "supplementary_data": {
                            "related_ids": {"order_id": "%s"}
                          }
                        }]
                      }
                    }
                    """.formatted(PAYMENT_CAPTURE_COMPLETED, captureId, merchantId, captureId, orderId);
        }

        @Test
        @DisplayName("PP-T3-W01: PAYMENT.CAPTURE.COMPLETED → appointment APPROVED")
        void webhook_captureCompleted_setsApproved() throws Exception {
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("ME4CVFEMSXU66");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-ABC");

            when(appointmentRepository.findByPaypalOrderId("ORDER-ABC"))
                    .thenReturn(Optional.of(appointment));
            lenient().when(appointmentRepository.save(any())).thenReturn(appointment);

            // PP-T4: stub token + verify endpoints (required for real signature verification)
            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();

            String payload = buildWebhookPayload("ME4CVFEMSXU66", "CAPTURE-XYZ", "ORDER-ABC");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            // Act — PP-T4: pass transmission headers + rawBody
            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            // Assert: appointment should be APPROVED with captureId and payerEmail
            verify(appointmentRepository).save(argThat(apt ->
                    apt.getPaypalPaymentStatus() == OnlinePaymentStatus.APPROVED
                            && "CAPTURE-XYZ".equals(apt.getPaypalCaptureId())
                            && "payer@test.com".equals(apt.getPaypalPayerEmail())));
        }

        @Test
        @DisplayName("PP-T3-W02: PAYMENT.CAPTURE.COMPLETED merchantId mismatch → NOT updated (anti-IDOR)")
        void webhook_captureCompleted_merchantIdMismatch_discarded() throws Exception {
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("LEGITIMATE-MERCHANT");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-IDOR");

            when(appointmentRepository.findByPaypalOrderId("ORDER-IDOR"))
                    .thenReturn(Optional.of(appointment));

            // PP-T4: sig verify passes — the anti-IDOR check (merchantId mismatch) is what rejects
            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();

            // ATTACKER sends webhook with a DIFFERENT merchant_id (their own account)
            String payload = buildWebhookPayload("ATTACKER-MERCHANT", "FAKE-CAPTURE", "ORDER-IDOR");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            // Act — PP-T4: pass transmission headers + rawBody
            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            // Assert: appointment was NOT updated — save() should NOT have been called
            verify(appointmentRepository, never()).save(any());
        }

        @Test
        @DisplayName("PP-T3-W03: PAYMENT.CAPTURE.REFUNDED → appointment REFUNDED")
        void webhook_refunded() throws Exception {
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("MERCHANT-1");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-REFUND");
            appointment.setPaypalPaymentStatus(OnlinePaymentStatus.APPROVED);

            when(appointmentRepository.findByPaypalOrderId("ORDER-REFUND"))
                    .thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);

            String payload = """
                    {
                      "event_type": "PAYMENT.CAPTURE.REFUNDED",
                      "resource": {
                        "id": "ORDER-REFUND",
                        "purchase_units": [{
                          "payee": {"merchant_id": "MERCHANT-1"},
                          "supplementary_data": {
                            "related_ids": {"order_id": "ORDER-REFUND"}
                          }
                        }]
                      }
                    }
                    """;
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            // PP-T4: stub token + verify
            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();

            service.processWebhookEvent(
                    PAYMENT_CAPTURE_REFUNDED, payloadNode, payload,
                    TEST_AUTH_ALGO, TEST_CERT_URL,
                    TEST_TRANSMISSION_ID, TEST_TRANSMISSION_SIG, TEST_TRANSMISSION_TIME);

            verify(appointmentRepository).save(argThat(apt ->
                    apt.getPaypalPaymentStatus() == OnlinePaymentStatus.REFUNDED));
        }

        @Test
        @DisplayName("PP-T3-W04: PAYMENT.CAPTURE.COMPLETED idempotent (already APPROVED) → no duplicate save")
        void webhook_alreadyApproved_idempotent() throws Exception {
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("MERCHANT-1");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-DUP");
            appointment.setPaypalPaymentStatus(OnlinePaymentStatus.APPROVED); // already set
            appointment.setPaypalCaptureId("EXISTING-CAPTURE");

            when(appointmentRepository.findByPaypalOrderId("ORDER-DUP"))
                    .thenReturn(Optional.of(appointment));

            // PP-T4: stub token + verify
            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();

            String payload = buildWebhookPayload("MERCHANT-1", "NEW-CAPTURE-ID", "ORDER-DUP");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            // Idempotency: no save when already APPROVED
            verify(appointmentRepository, never()).save(any());
        }

        @Test
        @DisplayName("PP-T3-W05: unknown orderId in webhook → graceful no-op (no exception)")
        void webhook_unknownOrderId_gracefulNoOp() throws Exception {
            // PP-T4: unknown order → appointment lookup returns empty → discard before token/verify call
            when(appointmentRepository.findByPaypalOrderId(anyString())).thenReturn(Optional.empty());

            String payload = """
                    {
                      "event_type": "PAYMENT.CAPTURE.COMPLETED",
                      "resource": {
                        "id": "UNKNOWN-ORDER",
                        "supplementary_data": {
                          "related_ids": {"order_id": "UNKNOWN-ORDER"}
                        }
                      }
                    }
                    """;
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            // Should not throw — return 200 to PayPal to avoid retry flood.
            // PP-T4: no token/verify stub needed — discards before reaching verify step
            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            verify(appointmentRepository, never()).save(any());
        }

        // ==================== LF-7 plumbing 2026-05-17: webhook con split ====================

        @Test
        @DisplayName("LF-7-W07: webhook con paypalPayoutProfessionalId=77 → verifica con webhookId+creds del profesional")
        void webhook_splitActive_verifiesWithProfessionalCredentials() throws Exception {
            // El webhook llega de PayPal — viene de la app del profesional (no del owner) porque
            // la orden vive en su cuenta. La firma se debe verificar con webhookId del PROFESIONAL.
            // Si verificáramos con webhookId del owner, PayPal devolvería verification_status=FAILURE
            // y todos los webhooks split se perderían silenciosamente. Bug crítico pre-fix.
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("OWNER-MERCHANT");  // owner tiene su merchantId, irrelevante acá

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-SPLIT-WH");
            appointment.setPaypalPayoutProfessionalId(77L);  // split aplicó en createOrder

            ProfessionalProfile prof = new ProfessionalProfile();
            prof.setId(77L);
            prof.setPaypalClientId("ProfClient77_AeA1QIZXiflr1_-r0U2q0G3HTestClientId123456789012345");
            prof.setPaypalClientSecretEncrypted("ProfSecret77_Plaintext1234567890");
            prof.setPaypalMode("SANDBOX");
            prof.setPaypalWebhookId("PROF-WEBHOOK-ID-99887766");
            prof.setPaypalMerchantId("PROF-MERCHANT-77");  // anti-IDOR matchea contra ESTE

            when(appointmentRepository.findByPaypalOrderId("ORDER-SPLIT-WH"))
                    .thenReturn(Optional.of(appointment));
            when(professionalProfileRepository.findById(77L)).thenReturn(Optional.of(prof));
            lenient().when(appointmentRepository.save(any())).thenReturn(appointment);

            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();

            // Webhook payload: el merchant_id en payee es del PROFESIONAL (la orden entró en su cuenta).
            String payload = buildWebhookPayload("PROF-MERCHANT-77", "CAPTURE-SPLIT-WH", "ORDER-SPLIT-WH");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            // Act
            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            // Assert: appointment fue APPROVED → significa que la verificación + anti-IDOR pasaron
            // → significa que usamos webhookId + credenciales + merchantId del PROFESIONAL.
            verify(appointmentRepository).save(argThat(apt ->
                    apt.getPaypalPaymentStatus() == OnlinePaymentStatus.APPROVED
                            && "CAPTURE-SPLIT-WH".equals(apt.getPaypalCaptureId())));

            // El profesional fue cargado para resolver el contexto de verificación
            verify(professionalProfileRepository, atLeastOnce()).findById(77L);
        }

        @Test
        @DisplayName("LF-7-W08: webhook con paypalPayoutProfessionalId=88 pero profesional desconectado → discard fail-closed")
        void webhook_splitActive_professionalWithoutCredentials_discardsFailClosed() throws Exception {
            // Caso degenerado: owner desconectó PayPal del profesional → no podemos verificar el
            // webhook (no tenemos credenciales para obtener access token contra PayPal verify).
            // Fail-closed: descartar silencioso, NO procesar como si fuera del owner (la firma
            // viene de la app del profesional, no matchearía).
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("OWNER-MERCHANT");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-SPLIT-LOST");
            appointment.setPaypalPayoutProfessionalId(88L);

            ProfessionalProfile profSinCreds = new ProfessionalProfile();
            profSinCreds.setId(88L);
            profSinCreds.setPaypalClientId(null);  // desconectado
            profSinCreds.setPaypalClientSecretEncrypted(null);

            when(appointmentRepository.findByPaypalOrderId("ORDER-SPLIT-LOST"))
                    .thenReturn(Optional.of(appointment));
            when(professionalProfileRepository.findById(88L)).thenReturn(Optional.of(profSinCreds));

            String payload = buildWebhookPayload("PROF-MERCHANT-88", "CAPTURE-LOST", "ORDER-SPLIT-LOST");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            // Act — NO debe tirar exception (sino el controller respondería 500 y PayPal retry storm)
            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            // Assert: el appointment NO fue tocado → fail-closed correcto
            verify(appointmentRepository, never()).save(any());
            // No invocamos PayPal API (sin credenciales no podemos ni obtener token)
            wireMockServer.verify(0, postRequestedFor(urlEqualTo("/v1/oauth2/token")));
        }

        @Test
        @DisplayName("PP-T3-W06: first webhook sets paypalMerchantId (trust-on-first-use)")
        void webhook_firstWebhook_setsMerchantId() throws Exception {
            Company company = buildCompany(1L, "LIVE");
            // paypalMerchantId is NULL — first webhook from this company
            company.setPaypalMerchantId(null);

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-FIRST");

            when(appointmentRepository.findByPaypalOrderId("ORDER-FIRST"))
                    .thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);
            when(companyRepository.save(any())).thenReturn(company);

            // PP-T4: stub token + verify
            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();

            String payload = buildWebhookPayload("NEW-MERCHANT-ID", "CAPTURE-FIRST", "ORDER-FIRST");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            // Company should be saved with the new merchantId
            verify(companyRepository).save(argThat(c ->
                    "NEW-MERCHANT-ID".equals(c.getPaypalMerchantId())));
        }
    }

    // ==================== connectAccount (D2 / D9 2026-05-10) ====================

    /**
     * D9 — tests del flujo de conexión inicial de credenciales PayPal.
     *
     * Cubre los 3 escenarios pedidos por el plan Bloque D:
     *  - validCredentials: PayPal /v1/oauth2/token devuelve 200 con access_token →
     *    Company queda con paypalEnabled=true, secret asignado, etc.
     *  - invalidCredentials: PayPal devuelve 401 → lanza InvalidPaypalCredentialsException
     *    y la Company NO se persiste (save() nunca se llama).
     *  - paypalApiUnreachable: PayPal devuelve 503 / network error → lanza
     *    PaypalConnectionException; Company tampoco se persiste.
     *
     * Patrón: WireMock controla el endpoint /v1/oauth2/token. CompanyRepository es mock
     * para verificar que save() se llama (o no se llama) exactamente cuando corresponde.
     */
    @Nested
    @DisplayName("connectAccount")
    class ConnectAccountTests {

        private static final String VALID_CLIENT_ID =
                "AeA1QIZXiflr1_-r0U2q0G3HConnectClientId12345678901234567890123456789012345678";
        private static final String VALID_SECRET =
                "TestConnectSecret123456789012345678901234567890123456789012345678901234567890";
        private static final String WEBHOOK_ID = "5YU60989W12345678";

        @Test
        @DisplayName("D9-CN01: validCredentials → persists company with paypalEnabled=true")
        void connectAccount_validCredentials_persistsAndEnables() {
            // Arrange
            Long companyId = 42L;
            // R-46: empezamos con una Company "limpia" (sin paypal previo) para verificar
            // que connectAccount sobre-escribe todos los campos.
            Company company = Company.builder()
                    .id(companyId)
                    .name("Clinica Connect Test")
                    .paypalEnabled(false)
                    .build();

            when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
            when(companyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // PayPal /v1/oauth2/token devuelve 200 con access_token válido
            stubTokenEndpoint(200, validTokenBody());

            // Act
            PaypalStatusDTO result = service.connectAccount(
                    companyId, VALID_CLIENT_ID, VALID_SECRET, "LIVE", WEBHOOK_ID);

            // Assert: el DTO devuelve estado conectado
            assertThat(result).isNotNull();
            assertThat(result.isEnabled()).isTrue();
            assertThat(result.isConnected()).isTrue();
            assertThat(result.isWebhookConfigured()).isTrue();
            assertThat(result.getMode()).isEqualTo("LIVE");

            // Assert: la Company se persistió con todos los campos PayPal asignados
            verify(companyRepository).save(argThat(c ->
                    Boolean.TRUE.equals(c.getPaypalEnabled())
                            && VALID_CLIENT_ID.equals(c.getPaypalClientId())
                            // R-46: en unit test el @Convert no corre — verificamos el TEXTO PLANO que
                            // el service asigna al field. En producción JPA cifra antes del INSERT.
                            && VALID_SECRET.equals(c.getPaypalClientSecretEncrypted())
                            && "LIVE".equals(c.getPaypalMode())
                            && WEBHOOK_ID.equals(c.getPaypalWebhookId())));
        }

        @Test
        @DisplayName("D9-CN02: PayPal 401 → InvalidPaypalCredentialsException, company NOT persisted")
        void connectAccount_invalidCredentials_throwsInvalidPaypalCredentialsException() {
            // Arrange
            Long companyId = 42L;
            Company company = Company.builder()
                    .id(companyId)
                    .name("Clinica 401 Test")
                    .paypalEnabled(false)
                    .build();

            when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

            // PayPal devuelve 401 (credenciales malas, modo cruzado, etc.)
            wireMockServer.stubFor(post(urlEqualTo("/v1/oauth2/token"))
                    .willReturn(aResponse()
                            .withStatus(401)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {"error":"invalid_client","error_description":"Client Authentication failed"}
                                    """)));

            // Act + Assert: lanza nuestra excepción de dominio con mensaje user-facing
            assertThatThrownBy(() -> service.connectAccount(
                    companyId, VALID_CLIENT_ID, "WrongSecret123456789012345678901234567890123456789012345678901234567890", "LIVE", null))
                    .isInstanceOf(InvalidPaypalCredentialsException.class)
                    .hasMessageContaining("credenciales");

            // CRÍTICO: si la validación falló, la Company NO debe persistirse — si no, queda
            // con credenciales malas + paypalEnabled=true y rompe el Smart Button en booking.
            verify(companyRepository, never()).save(any());
        }

        @Test
        @DisplayName("D9-CN03: PayPal 503 → PaypalConnectionException, company NOT persisted")
        void connectAccount_paypalApiUnreachable_throwsPaypalConnectionException() {
            // Arrange
            Long companyId = 42L;
            Company company = Company.builder()
                    .id(companyId)
                    .name("Clinica 503 Test")
                    .paypalEnabled(false)
                    .build();

            when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

            // PayPal 503 — outage transitorio
            wireMockServer.stubFor(post(urlEqualTo("/v1/oauth2/token"))
                    .willReturn(aResponse()
                            .withStatus(503)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {"name":"SERVICE_UNAVAILABLE","message":"PayPal is unavailable"}
                                    """)));

            // Act + Assert: lanza PaypalConnectionException con mensaje "intentá de nuevo"
            assertThatThrownBy(() -> service.connectAccount(
                    companyId, VALID_CLIENT_ID, VALID_SECRET, "SANDBOX", null))
                    .isInstanceOf(PaypalConnectionException.class)
                    .hasMessageContaining("PayPal");

            // R-46: el outage de PayPal es transitorio — no persistimos hasta poder validar.
            verify(companyRepository, never()).save(any());
        }

        @Test
        @DisplayName("D9-CN04: companyId not found → EntityNotFoundException, no PayPal call")
        void connectAccount_companyNotFound_throwsEntityNotFound() {
            // R-46: test adicional para cubrir el guard de existencia de la empresa.
            // Si companyId no existe, ni siquiera llamamos a PayPal.
            when(companyRepository.findById(999L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.connectAccount(
                    999L, VALID_CLIENT_ID, VALID_SECRET, "LIVE", null))
                    .isInstanceOf(EntityNotFoundException.class)
                    .hasMessageContaining("Empresa no encontrada");

            // Verificamos que NO se llamó al endpoint /v1/oauth2/token de PayPal:
            // ahorra recursos cuando hay un companyId malformado.
            wireMockServer.verify(0, postRequestedFor(urlEqualTo("/v1/oauth2/token")));
            verify(companyRepository, never()).save(any());
        }
    }

    // ==================== CR-01: webhook dedup by transmissionId (2026-05-17) ====================

    /**
     * CR-01 fix (2026-05-17): verifica que el primer webhook se procesa y el segundo retry
     * (mismo transmissionId) short-circuita silencioso. Sin dedup, dos retries concurrentes
     * dispararían OptimisticLockException → 500 → PayPal retry storm.
     */
    @Nested
    @DisplayName("CR-01 webhook dedup")
    class WebhookDedupTests {

        private static final String PAYMENT_CAPTURE_COMPLETED = "PAYMENT.CAPTURE.COMPLETED";

        @Test
        @DisplayName("CR-01-D01: webhook duplicado (mismo transmissionId) → segundo retry short-circuita sin tocar appointment")
        void webhook_duplicateTransmissionId_shortCircuits() throws Exception {
            // El primer webhook persiste el row de dedup; el segundo intenta INSERT + recibe
            // DataIntegrityViolationException de la UNIQUE constraint → retornar 200 OK sin
            // procesar nada. Mockeamos directamente el comportamiento del repo.
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("MERCH-DEDUP");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-DEDUP");

            when(appointmentRepository.findByPaypalOrderId("ORDER-DEDUP"))
                    .thenReturn(Optional.of(appointment));

            // CR-01: stub el dedup repo para que la PRIMERA invocación pase (devuelve la entity)
            // y la SEGUNDA tire DataIntegrityViolationException (simulando UNIQUE collision).
            // saveAndFlush es el método invocado en el código de producción.
            when(paypalWebhookEventLogRepository.saveAndFlush(any(com.vinda.vinda.model.entity.PaypalWebhookEventLog.class)))
                    .thenAnswer(inv -> inv.getArgument(0))
                    .thenThrow(new org.springframework.dao.DataIntegrityViolationException(
                            "Duplicate entry for key 'uk_paypal_webhook_event_log_transmission_id'"));

            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();
            lenient().when(appointmentRepository.save(any())).thenReturn(appointment);

            String payload = buildWebhookPayload("MERCH-DEDUP", "CAPTURE-DEDUP", "ORDER-DEDUP");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            // Primer retry: procesa normalmente
            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            // Segundo retry CON EL MISMO transmissionId: short-circuit sin tocar appointment.
            // Reset counters para verificar específicamente el segundo retry.
            org.mockito.Mockito.clearInvocations(appointmentRepository);
            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            // Assert: segundo retry NO invocó save() en appointment (short-circuit antes de procesar)
            verify(appointmentRepository, never()).save(any());
            // Y NO consultó el appointment por orderId — short-circuit antes de ese lookup.
            verify(appointmentRepository, never()).findByPaypalOrderId(anyString());
            // El dedup repo fue invocado 2 veces total (primer + segundo intento) — la UNIQUE
            // del DB es quien decide quién gana, no la app.
            verify(paypalWebhookEventLogRepository, times(2)).saveAndFlush(any());
        }

        private String buildWebhookPayload(String merchantId, String captureId, String orderId) {
            return """
                    {
                      "event_type": "PAYMENT.CAPTURE.COMPLETED",
                      "resource": {
                        "id": "%s",
                        "status": "COMPLETED",
                        "payer": {"email_address": "payer@test.com"},
                        "purchase_units": [{
                          "payee": {"merchant_id": "%s"},
                          "payments": {
                            "captures": [{
                              "id": "%s",
                              "status": "COMPLETED",
                              "amount": {"currency_code": "USD", "value": "10.00"}
                            }]
                          },
                          "supplementary_data": {
                            "related_ids": {"order_id": "%s"}
                          }
                        }]
                      }
                    }
                    """.formatted(captureId, merchantId, captureId, orderId);
        }
    }

    // ==================== CR-02: payout audit log on APPROVED (2026-05-17) ====================

    /**
     * CR-02 fix (2026-05-17): cada webhook PAYMENT.CAPTURE.COMPLETED que transiciona PENDING→APPROVED
     * debe escribir 1 row en paypal_payout_log con snapshot de quién cobró. 3 escenarios:
     * owner-deposit (seña), owner-remaining-fallback (saldo pero split off), professional-split.
     */
    @Nested
    @DisplayName("CR-02 payout log")
    class PayoutLogTests {

        private static final String PAYMENT_CAPTURE_COMPLETED = "PAYMENT.CAPTURE.COMPLETED";

        @Test
        @DisplayName("CR-02-P01: webhook APPROVED con depositAmountAtBooking>0 + payoutProfessionalId=NULL → payoutMode=OWNER_DEPOSIT")
        void webhook_ownerDeposit_logsPayoutOwnerDeposit() throws Exception {
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("MERCH-OWNER-DEP");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-DEP");
            // Seña configurada → depositAmountAtBooking > 0
            appointment.setDepositAmountAtBooking(new BigDecimal("3.00"));
            // payoutProfessionalId NULL → owner cobró
            appointment.setPaypalPayoutProfessionalId(null);

            when(appointmentRepository.findByPaypalOrderId("ORDER-DEP"))
                    .thenReturn(Optional.of(appointment));
            lenient().when(appointmentRepository.save(any())).thenReturn(appointment);
            when(paypalWebhookEventLogRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();

            String payload = buildPayload("MERCH-OWNER-DEP", "CAP-DEP", "ORDER-DEP", "3.00");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            // CR-02: 1 row escrito en payout log con payoutMode=OWNER_DEPOSIT, professionalId=null
            verify(paypalPayoutLogRepository).save(argThat(row ->
                    row.getCompanyId().equals(1L)
                            && row.getAppointmentId().equals(100L)
                            && row.getProfessionalId() == null  // owner cobró
                            && "OWNER_DEPOSIT".equals(row.getPayoutMode())
                            && "ORDER-DEP".equals(row.getPaypalOrderId())));
        }

        @Test
        @DisplayName("CR-02-P02: webhook APPROVED con depositAmountAtBooking=null + payoutProfessionalId=NULL → payoutMode=OWNER_REMAINING_FALLBACK")
        void webhook_ownerFallback_logsPayoutOwnerFallback() throws Exception {
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("MERCH-FB");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-FB");
            // No hay seña configurada
            appointment.setDepositAmountAtBooking(null);
            appointment.setPaypalPayoutProfessionalId(null);

            when(appointmentRepository.findByPaypalOrderId("ORDER-FB"))
                    .thenReturn(Optional.of(appointment));
            lenient().when(appointmentRepository.save(any())).thenReturn(appointment);
            when(paypalWebhookEventLogRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();

            String payload = buildPayload("MERCH-FB", "CAP-FB", "ORDER-FB", "10.00");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            verify(paypalPayoutLogRepository).save(argThat(row ->
                    row.getProfessionalId() == null
                            && "OWNER_REMAINING_FALLBACK".equals(row.getPayoutMode())));
        }

        @Test
        @DisplayName("CR-02-P03: webhook APPROVED con payoutProfessionalId=77 → payoutMode=PROFESSIONAL_SPLIT + professionalId snapshot=77")
        void webhook_professionalSplit_logsPayoutSplit() throws Exception {
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("MERCH-OWNER");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-SPLIT");
            appointment.setPaypalPayoutProfessionalId(77L);

            ProfessionalProfile prof = new ProfessionalProfile();
            prof.setId(77L);
            prof.setPaypalClientId("ProfClient77_AeA1QIZXiflr1_-r0U2q0G3HTestClientId123456789012345");
            prof.setPaypalClientSecretEncrypted("ProfSecret77_Plaintext1234567890");
            prof.setPaypalMode("SANDBOX");
            prof.setPaypalWebhookId("PROF-WH-77");
            prof.setPaypalMerchantId("MERCH-PROF-77");

            when(appointmentRepository.findByPaypalOrderId("ORDER-SPLIT"))
                    .thenReturn(Optional.of(appointment));
            when(professionalProfileRepository.findById(77L)).thenReturn(Optional.of(prof));
            lenient().when(appointmentRepository.save(any())).thenReturn(appointment);
            when(paypalWebhookEventLogRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

            stubTokenEndpoint(200, validTokenBody());
            stubVerifySignatureSuccess();

            String payload = buildPayload("MERCH-PROF-77", "CAP-SPLIT", "ORDER-SPLIT", "50.00");
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            processWebhookWithValidSig(PAYMENT_CAPTURE_COMPLETED, payloadNode, payload);

            verify(paypalPayoutLogRepository).save(argThat(row ->
                    row.getProfessionalId() != null
                            && row.getProfessionalId().equals(77L)
                            && "PROFESSIONAL_SPLIT".equals(row.getPayoutMode())
                            && "ORDER-SPLIT".equals(row.getPaypalOrderId())));
        }

        private String buildPayload(String merchantId, String captureId, String orderId, String amount) {
            return """
                    {
                      "event_type": "PAYMENT.CAPTURE.COMPLETED",
                      "resource": {
                        "id": "%s",
                        "status": "COMPLETED",
                        "payer": {"email_address": "payer@test.com"},
                        "purchase_units": [{
                          "payee": {"merchant_id": "%s"},
                          "payments": {
                            "captures": [{
                              "id": "%s",
                              "status": "COMPLETED",
                              "amount": {"currency_code": "USD", "value": "%s"}
                            }]
                          },
                          "supplementary_data": {
                            "related_ids": {"order_id": "%s"}
                          }
                        }]
                      }
                    }
                    """.formatted(captureId, merchantId, captureId, amount, orderId);
        }
    }

    // ==================== CR-03: captureOrder 422 guard captureId previo (2026-05-17) ====================

    /**
     * CR-03 fix (2026-05-17): cuando PayPal devuelve 422 ORDER_ALREADY_CAPTURED, extractCaptureNode
     * retorna null. Antes sobreescribíamos captureId con null borrando el audit trail. Ahora
     * preservamos el captureId previo.
     */
    @Nested
    @DisplayName("CR-03 captureOrder 422 guard")
    class CaptureGuardTests {

        @Test
        @DisplayName("CR-03-G01: PayPal 422 ORDER_ALREADY_CAPTURED + captureId previo seteado → NO sobreescribir con null")
        void captureOrder_422_preservesPreviousCaptureId() {
            Company company = buildCompany(1L, "LIVE");
            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-422");
            // captureId previo (de un capture anterior O webhook que setearon esto) — NO debe perderse
            appointment.setPaypalCaptureId("PREVIOUS-CAPTURE-ABC");

            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenReturn(appointment);

            stubTokenEndpoint(200, validTokenBody());

            // PayPal 422 ORDER_ALREADY_CAPTURED — el JSON body NO tiene purchase_units en la forma
            // que extractCaptureNode espera → retorna null. Antes del fix, eso disparaba
            // appointment.setPaypalCaptureId(null) borrando "PREVIOUS-CAPTURE-ABC".
            wireMockServer.stubFor(post(urlPathEqualTo("/v2/checkout/orders/ORDER-422/capture"))
                    .willReturn(aResponse()
                            .withStatus(422)
                            .withHeader("Content-Type", "application/json")
                            .withBody("""
                                    {
                                      "name": "UNPROCESSABLE_ENTITY",
                                      "details": [{"issue":"ORDER_ALREADY_CAPTURED"}],
                                      "message": "The order has already been captured"
                                    }
                                    """)));

            // Act — no debe tirar (idempotencia 422)
            PaypalCaptureResultDTO result = service.captureOrder("ORDER-422", 100L);

            // Assert CR-03: el appointment SIGUE con el captureId previo intacto.
            // Si el guard del fix no existe, save() recibe un appointment con captureId=null
            // y el audit trail queda huérfano.
            assertThat(result).isNotNull();
            verify(appointmentRepository).save(argThat(apt ->
                    "PREVIOUS-CAPTURE-ABC".equals(apt.getPaypalCaptureId())));
        }
    }

    // ==================== CR-04: unverifiable webhook persistence (2026-05-17) ====================

    /**
     * CR-04 fix (2026-05-17): cuando el profesional perdió credenciales entre createOrder y el
     * webhook (owner desconectó PayPal del prof), persistir el rawBody en paypal_unverifiable_webhook
     * antes de descartar. Antes: descarte silencioso → cliente paga + profesional recibe en su
     * cuenta PayPal + VINDA queda PENDING para siempre. Ahora: row habilita recovery manual.
     */
    @Nested
    @DisplayName("CR-04 unverifiable webhook persistence")
    class UnverifiableWebhookTests {

        @Test
        @DisplayName("CR-04-U01: webhook con profesional desconectado mid-flow → persiste PaypalUnverifiableWebhook + fail-closed")
        void webhook_professionalDisconnected_persistsUnverifiableRow() throws Exception {
            // Setup: el split aplicó en createOrder pero entre createOrder y el webhook el owner
            // desconectó PayPal del profesional (paypalClientId=null). resolveWebhookVerifyContext
            // retorna null → fail-closed. ANTES descartaba silencioso. AHORA persiste el row.
            Company company = buildCompany(1L, "LIVE");
            company.setPaypalMerchantId("OWNER-MERCH");

            Appointment appointment = buildAppointment(100L, company);
            appointment.setPaypalOrderId("ORDER-LIMBO");
            appointment.setPaypalPayoutProfessionalId(88L);

            ProfessionalProfile profSinCreds = new ProfessionalProfile();
            profSinCreds.setId(88L);
            profSinCreds.setPaypalClientId(null);  // desconectado
            profSinCreds.setPaypalClientSecretEncrypted(null);

            when(appointmentRepository.findByPaypalOrderId("ORDER-LIMBO"))
                    .thenReturn(Optional.of(appointment));
            when(professionalProfileRepository.findById(88L)).thenReturn(Optional.of(profSinCreds));
            when(paypalWebhookEventLogRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

            String payload = """
                    {
                      "event_type": "PAYMENT.CAPTURE.COMPLETED",
                      "resource": {
                        "id": "CAP-LIMBO",
                        "purchase_units": [{
                          "payee": {"merchant_id": "PROF-MERCH-88"},
                          "supplementary_data": {
                            "related_ids": {"order_id": "ORDER-LIMBO"}
                          }
                        }]
                      }
                    }
                    """;
            com.fasterxml.jackson.databind.JsonNode payloadNode = objectMapper.readTree(payload);

            // Act — NO debe tirar (controller necesita 200 para PayPal)
            processWebhookWithValidSig("PAYMENT.CAPTURE.COMPLETED", payloadNode, payload);

            // Assert CR-04: row persistido con rawBody completo + reason + appointmentId
            verify(paypalUnverifiableWebhookRepository).save(argThat(row ->
                    row.getCompanyId().equals(1L)
                            && row.getAppointmentId().equals(100L)
                            && row.getProfessionalId().equals(88L)
                            && row.getRawBody() != null
                            && row.getRawBody().contains("ORDER-LIMBO")
                            && row.getReason() != null
                            && !row.getReason().isBlank()));

            // Y fail-closed: appointment NO se tocó (no APPROVED), NO se llamó PayPal API
            verify(appointmentRepository, never()).save(any());
            wireMockServer.verify(0, postRequestedFor(urlEqualTo("/v1/oauth2/token")));
        }
    }
}
