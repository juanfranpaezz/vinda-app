package com.vinda.vinda.paypal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.vinda.vinda.service.paypal.PaypalApiClient;
import com.vinda.vinda.service.paypal.PaypalWebhookVerifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * PP-T4 2026-05-06 — Unit tests for the real PaypalWebhookVerifier.
 *
 * Strategy: WireMock mocks the PayPal API endpoints:
 *   - POST /v1/oauth2/token — not called by verifier directly (token is passed in)
 *   - POST /v1/notifications/verify-webhook-signature — the core endpoint under test
 *
 * Tested cases (6 minimum per brief, plus 3 extra for completeness):
 *   V01 — happy path: SUCCESS → returns true
 *   V02 — FAILURE response → returns false (fail-closed)
 *   V03 — missing header (certUrl blank) → returns false before calling PayPal
 *   V04 — missing webhookId (null) → returns false before calling PayPal
 *   V05 — certUrl blocked by SSRF guard → returns false before calling PayPal
 *   V06 — network timeout → returns false (fail-closed)
 *   V07 — PayPal returns 401 (token expired) → returns false (fail-closed)
 *   V08 — PayPal returns 5xx → returns false (fail-closed)
 *   V09 — malformed JSON response from PayPal → returns false (fail-closed)
 */
@DisplayName("PaypalWebhookVerifier — PP-T4 real verification tests")
class PaypalWebhookVerifierTest {

    private WireMockServer wireMockServer;
    private String paypalBaseUrl;
    private PaypalWebhookVerifier verifier;

    // Fixed test values — cert URL must match allowed PayPal domain (SSRF guard)
    private static final String VALID_CERT_URL      = "https://api.paypal.com/v1/notifications/certs/CERT-360caa42-fca2a594-1d93a270";
    private static final String SANDBOX_CERT_URL    = "https://api.sandbox.paypal.com/v1/notifications/certs/CERT-sandbox-test";
    private static final String AUTH_ALGO           = "SHA256withRSA";
    private static final String TRANSMISSION_ID     = "4cdba910-cb60-11e8-aef4-4b8bab23cc94";
    private static final String TRANSMISSION_SIG    = "FakeBase64SignatureForTests==";
    private static final String TRANSMISSION_TIME   = "2026-05-06T12:00:00Z";
    private static final String WEBHOOK_ID          = "5YU60989W12345678";
    private static final String ACCESS_TOKEN        = "TestBearerToken1234567890";
    private static final String RAW_BODY            = "{\"id\":\"EVT-001\",\"event_type\":\"PAYMENT.CAPTURE.COMPLETED\"}";

    @BeforeEach
    void setUp() {
        wireMockServer = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        wireMockServer.start();
        WireMock.configureFor("localhost", wireMockServer.port());
        paypalBaseUrl = "http://localhost:" + wireMockServer.port();

        // Short timeouts for test speed — V06 timeout test overrides read timeout
        RestTemplate restTemplate = new RestTemplateBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .readTimeout(Duration.ofSeconds(2))
                .build();

        ObjectMapper objectMapper = new ObjectMapper();
        PaypalApiClient apiClient = new PaypalApiClient(restTemplate, objectMapper);
        verifier = new PaypalWebhookVerifier(apiClient);
    }

    @AfterEach
    void tearDown() {
        wireMockServer.stop();
    }

    // ==================== Happy path ====================

    @Nested
    @DisplayName("V01 — Happy path: SUCCESS")
    class HappyPath {

        @Test
        @DisplayName("PayPal returns verification_status=SUCCESS → verify() returns true")
        void verify_successResponse_returnsTrue() {
            wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .willReturn(aResponse()
                            .withStatus(200)
                            .withHeader("Content-Type", "application/json")
                            .withBody("{\"verification_status\":\"SUCCESS\"}")));

            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isTrue();

            // Verify exactly 1 call to PayPal verify endpoint with correct body structure
            wireMockServer.verify(1, postRequestedFor(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .withRequestBody(matchingJsonPath("$.webhook_id", equalTo(WEBHOOK_ID)))
                    .withRequestBody(matchingJsonPath("$.auth_algo", equalTo(AUTH_ALGO)))
                    .withRequestBody(matchingJsonPath("$.transmission_id", equalTo(TRANSMISSION_ID)))
                    .withRequestBody(matchingJsonPath("$.cert_url", equalTo(VALID_CERT_URL))));
        }

        @Test
        @DisplayName("Sandbox certUrl (api.sandbox.paypal.com) passes SSRF guard → returns true on SUCCESS")
        void verify_sandboxCertUrl_passes() {
            wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .willReturn(aResponse()
                            .withStatus(200)
                            .withHeader("Content-Type", "application/json")
                            .withBody("{\"verification_status\":\"SUCCESS\"}")));

            boolean result = verifier.verify(
                    AUTH_ALGO, SANDBOX_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isTrue();
        }
    }

    // ==================== Fail-closed: FAILURE response ====================

    @Nested
    @DisplayName("V02 — FAILURE response from PayPal")
    class FailureResponse {

        @Test
        @DisplayName("PayPal returns verification_status=FAILURE → verify() returns false (fail-closed)")
        void verify_failureResponse_returnsFalse() {
            // PP-T0 PoC confirmed this exact response (14_verify_signature.json: {"verification_status":"FAILURE"})
            wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .willReturn(aResponse()
                            .withStatus(200)
                            .withHeader("Content-Type", "application/json")
                            .withBody("{\"verification_status\":\"FAILURE\"}")));

            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
        }
    }

    // ==================== Fail-closed: missing headers ====================

    @Nested
    @DisplayName("V03 — Missing required headers → fail-closed before calling PayPal")
    class MissingHeaders {

        @Test
        @DisplayName("certUrl blank → returns false, no PayPal call made")
        void verify_blankCertUrl_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    AUTH_ALGO, "", TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            // Verify PayPal was NOT called (fail-closed before HTTP request)
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        @DisplayName("authAlgo null → returns false, no PayPal call made")
        void verify_nullAuthAlgo_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    null, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        @DisplayName("transmissionId blank → returns false, no PayPal call made")
        void verify_blankTransmissionId_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, "   ",
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        @DisplayName("transmissionSig null → returns false, no PayPal call made")
        void verify_nullTransmissionSig_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    null, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        @DisplayName("transmissionTime blank → returns false, no PayPal call made")
        void verify_blankTransmissionTime_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, "", WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }
    }

    // ==================== Fail-closed: missing webhookId ====================

    @Nested
    @DisplayName("V04 — Missing webhookId (owner hasn't completed setup)")
    class MissingWebhookId {

        @Test
        @DisplayName("webhookId null (Company.paypalWebhookId not set) → returns false, no PayPal call")
        void verify_nullWebhookId_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, null,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        @DisplayName("webhookId blank → returns false, no PayPal call")
        void verify_blankWebhookId_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, "   ",
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }
    }

    // ==================== Fail-closed: SSRF guard ====================

    @Nested
    @DisplayName("V05 — certUrl blocked by SSRF guard")
    class SsrfGuard {

        @Test
        @DisplayName("certUrl pointing to internal IP → rejected before calling PayPal")
        void verify_internalIpCertUrl_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    AUTH_ALGO, "http://169.254.169.254/latest/meta-data/", TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        @DisplayName("certUrl pointing to attacker-controlled domain → rejected")
        void verify_attackerDomainCertUrl_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    AUTH_ALGO, "https://evil.attacker.com/fake-cert", TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        @DisplayName("certUrl pointing to api.notpaypal.com (lookalike) → rejected")
        void verify_lookalikeDomainCertUrl_returnsFalse_noCalls() {
            boolean result = verifier.verify(
                    AUTH_ALGO, "https://api.notpaypal.com/certs/CERT-fake", TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }
    }

    // ==================== Fail-closed: network timeout ====================

    @Nested
    @DisplayName("V06 — Network timeout → fail-closed")
    class NetworkTimeout {

        @Test
        @DisplayName("PayPal verify endpoint delays past readTimeout → returns false (fail-closed)")
        void verify_networkTimeout_returnsFalse() {
            // WireMock delayed response: 5s >> 2s readTimeout configured in setUp()
            // Fail-closed: a slow PayPal verify = reject the webhook (never process unverified)
            wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .willReturn(aResponse()
                            .withStatus(200)
                            .withHeader("Content-Type", "application/json")
                            .withBody("{\"verification_status\":\"SUCCESS\"}")
                            .withFixedDelay(5_000))); // 5 seconds > 2s readTimeout

            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
        }
    }

    // ==================== Fail-closed: HTTP errors ====================

    @Nested
    @DisplayName("V07/V08 — HTTP errors from PayPal verify endpoint")
    class HttpErrors {

        @Test
        @DisplayName("V07 — PayPal returns 401 (token expired) → returns false (fail-closed)")
        void verify_401Unauthorized_returnsFalse() {
            wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .willReturn(aResponse()
                            .withStatus(401)
                            .withHeader("Content-Type", "application/json")
                            .withBody("{\"error\":\"invalid_token\"}")));

            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("V08 — PayPal returns 500 (server error) → returns false (fail-closed)")
        void verify_500ServerError_returnsFalse() {
            // Fail-closed on PayPal outage: don't process unverified webhooks during PayPal downtime
            wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .willReturn(aResponse()
                            .withStatus(500)
                            .withHeader("Content-Type", "application/json")
                            .withBody("{\"error\":\"internal_server_error\"}")));

            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("PayPal returns 400 (bad request, bad webhook_id) → returns false (fail-closed)")
        void verify_400BadRequest_returnsFalse() {
            wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .willReturn(aResponse()
                            .withStatus(400)
                            .withHeader("Content-Type", "application/json")
                            .withBody("{\"name\":\"INVALID_PARAMETER\",\"message\":\"webhook_id is invalid\"}")));

            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, "INVALID-WEBHOOK-ID",
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
        }
    }

    // ==================== Fail-closed: malformed response ====================

    @Nested
    @DisplayName("V09 — Malformed PayPal response → fail-closed")
    class MalformedResponse {

        @Test
        @DisplayName("PayPal returns non-JSON response → returns false (fail-closed)")
        void verify_nonJsonResponse_returnsFalse() {
            wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .willReturn(aResponse()
                            .withStatus(200)
                            .withHeader("Content-Type", "text/html")
                            .withBody("<html>Service Unavailable</html>")));

            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("PayPal returns JSON with missing verification_status field → returns false (fail-closed)")
        void verify_missingVerificationStatusField_returnsFalse() {
            // Empty JSON — verification_status absent → asText(null) = null → not "SUCCESS" → fail-closed
            wireMockServer.stubFor(post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                    .willReturn(aResponse()
                            .withStatus(200)
                            .withHeader("Content-Type", "application/json")
                            .withBody("{\"unexpected_field\":\"something\"}")));

            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    RAW_BODY, paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("rawBody is invalid JSON → returns false before calling PayPal")
        void verify_invalidJsonRawBody_returnsFalse_noCalls() {
            // Invalid JSON body — cannot parse to include as webhook_event in request
            boolean result = verifier.verify(
                    AUTH_ALGO, VALID_CERT_URL, TRANSMISSION_ID,
                    TRANSMISSION_SIG, TRANSMISSION_TIME, WEBHOOK_ID,
                    "NOT VALID JSON {{{", paypalBaseUrl, ACCESS_TOKEN);

            assertThat(result).isFalse();
            wireMockServer.verify(0, postRequestedFor(anyUrl()));
        }
    }
}
