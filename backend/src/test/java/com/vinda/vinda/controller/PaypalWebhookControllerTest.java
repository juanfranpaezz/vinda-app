package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.service.PaypalPaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Unit tests for {@link PaypalWebhookController} (PP-T6 2026-05-06).
 *
 * Design decisions under test:
 *   - ALWAYS return 200 OK regardless of validation outcome or service exception.
 *     (Non-2xx would trigger PayPal's 3-day retry mechanism.)
 *   - rawBody is passed as String to processWebhookEvent — NOT deserialized into a DTO first.
 *     Signature verification (PP-T4) requires the exact bytes PayPal signed.
 *   - Missing any PAYPAL-* header → silent discard + 200 (no 4xx info leak).
 *   - Empty body → silent discard + 200.
 *   - Service exception → log ERROR + return 200 (no retry storm).
 *
 * Uses @ExtendWith(MockitoExtension) + MockMvcBuilders.standaloneSetup — no Spring context,
 * no SecurityConfig loading. The permitAll() SecurityConfig change is verified via grep in the
 * IAPI REC R-phase, not here (controller unit test scope).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PaypalWebhookController — PP-T6 webhook endpoint")
class PaypalWebhookControllerTest {

    private MockMvc mockMvc;

    @Mock
    private PaypalPaymentService paypalPaymentService;

    // Real ObjectMapper — we want to test actual JSON parsing behaviour, not mock it.
    // This matches production: the controller uses the Spring-injected ObjectMapper bean.
    @InjectMocks
    private PaypalWebhookController controller;

    // Reference payload: a minimal but structurally valid PAYMENT.CAPTURE.COMPLETED event.
    // rawBody is stored as a constant so tests can verify it is passed byte-for-byte
    // (not pretty-printed, not reordered) to processWebhookEvent.
    private static final String VALID_BODY =
            "{\"id\":\"WH-001\",\"event_type\":\"PAYMENT.CAPTURE.COMPLETED\","
            + "\"resource\":{\"id\":\"CAP-001\","
            + "\"purchase_units\":[{\"supplementary_data\":{\"related_ids\":{\"order_id\":\"ORD-001\"}}}]}}";

    private static final String AUTH_ALGO      = "SHA256withRSA";
    private static final String CERT_URL       = "https://api.paypal.com/v1/notifications/certs/CERT-360caa42-fea8-4c2a-9237-64e6b64d7731";
    private static final String TRANSMISSION_ID   = "TXID-TEST-001";
    private static final String TRANSMISSION_SIG  = "sig_base64==";
    private static final String TRANSMISSION_TIME = "2026-05-06T00:00:01Z";

    @BeforeEach
    void setUp() {
        // Inject real ObjectMapper — required because @InjectMocks won't inject field-initialized values.
        // PaypalWebhookController declares 'private final ObjectMapper objectMapper' injected via constructor.
        controller = new PaypalWebhookController(paypalPaymentService, new ObjectMapper());
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    // ==================== Test 1: Happy path ====================

    @Test
    @DisplayName("T1 — valid headers + valid payload + service OK → 200 + service called once")
    void happyPath_returns200AndCallsService() throws Exception {
        // Service is lenient: just verify it was called; what it does internally is PP-T4's responsibility.
        doNothing().when(paypalPaymentService).processWebhookEvent(
                eq("PAYMENT.CAPTURE.COMPLETED"),
                any(),
                eq(VALID_BODY),         // rawBody must be byte-for-byte original string
                eq(AUTH_ALGO),
                eq(CERT_URL),
                eq(TRANSMISSION_ID),
                eq(TRANSMISSION_SIG),
                eq(TRANSMISSION_TIME));

        mockMvc.perform(post("/api/paypal/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY)
                        .header("paypal-auth-algo", AUTH_ALGO)
                        .header("paypal-cert-url", CERT_URL)
                        .header("paypal-transmission-id", TRANSMISSION_ID)
                        .header("paypal-transmission-sig", TRANSMISSION_SIG)
                        .header("paypal-transmission-time", TRANSMISSION_TIME))
                .andExpect(status().isOk());

        // Verify service received the EXACT rawBody string — not a pretty-printed/reordered version.
        // This is the primary invariant of PP-T6: byte-for-byte preservation for HMAC.
        verify(paypalPaymentService, times(1)).processWebhookEvent(
                eq("PAYMENT.CAPTURE.COMPLETED"),
                any(),
                eq(VALID_BODY),
                eq(AUTH_ALGO),
                eq(CERT_URL),
                eq(TRANSMISSION_ID),
                eq(TRANSMISSION_SIG),
                eq(TRANSMISSION_TIME));
    }

    // ==================== Test 2: Missing header PAYPAL-AUTH-ALGO ====================

    @Test
    @DisplayName("T2 — missing PAYPAL-AUTH-ALGO header → 200 + service NOT called")
    void missingAuthAlgo_returns200_serviceNotCalled() throws Exception {
        mockMvc.perform(post("/api/paypal/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY)
                        // authAlgo header intentionally omitted
                        .header("paypal-cert-url", CERT_URL)
                        .header("paypal-transmission-id", TRANSMISSION_ID)
                        .header("paypal-transmission-sig", TRANSMISSION_SIG)
                        .header("paypal-transmission-time", TRANSMISSION_TIME))
                .andExpect(status().isOk());

        // Service must NOT be called — silent reject protects against info disclosure.
        // Returning 4xx would tell the caller which header was missing.
        verifyNoInteractions(paypalPaymentService);
    }

    // ==================== Test 3: Empty body ====================

    @Test
    @DisplayName("T3 — empty body → 200 + service NOT called")
    void emptyBody_returns200_serviceNotCalled() throws Exception {
        mockMvc.perform(post("/api/paypal/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("")
                        .header("paypal-auth-algo", AUTH_ALGO)
                        .header("paypal-cert-url", CERT_URL)
                        .header("paypal-transmission-id", TRANSMISSION_ID)
                        .header("paypal-transmission-sig", TRANSMISSION_SIG)
                        .header("paypal-transmission-time", TRANSMISSION_TIME))
                .andExpect(status().isOk());

        verifyNoInteractions(paypalPaymentService);
    }

    // ==================== Test 4: Service throws exception ====================

    @Test
    @DisplayName("T4 — service throws RuntimeException → 200 (no retry storm)")
    void serviceThrowsException_returns200_noRetryStorm() throws Exception {
        // Simulate an unexpected failure inside processWebhookEvent
        // (e.g., PayPal verify endpoint timeout, DB unreachable).
        doThrow(new RuntimeException("Simulated DB failure"))
                .when(paypalPaymentService).processWebhookEvent(
                        anyString(), any(), anyString(),
                        anyString(), anyString(), anyString(), anyString(), anyString());

        mockMvc.perform(post("/api/paypal/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY)
                        .header("paypal-auth-algo", AUTH_ALGO)
                        .header("paypal-cert-url", CERT_URL)
                        .header("paypal-transmission-id", TRANSMISSION_ID)
                        .header("paypal-transmission-sig", TRANSMISSION_SIG)
                        .header("paypal-transmission-time", TRANSMISSION_TIME))
                // Must still return 200 — NOT 500. A 500 would trigger PayPal's retry mechanism.
                .andExpect(status().isOk());
    }

    // ==================== Test 5: Invalid JSON body ====================

    @Test
    @DisplayName("T5 — body is not valid JSON → 200 + service NOT called")
    void invalidJsonBody_returns200_serviceNotCalled() throws Exception {
        // Controller must not propagate Jackson parse errors to the caller.
        mockMvc.perform(post("/api/paypal/webhook")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("this is not json at all {{{")
                        .header("paypal-auth-algo", AUTH_ALGO)
                        .header("paypal-cert-url", CERT_URL)
                        .header("paypal-transmission-id", TRANSMISSION_ID)
                        .header("paypal-transmission-sig", TRANSMISSION_SIG)
                        .header("paypal-transmission-time", TRANSMISSION_TIME))
                .andExpect(status().isOk());

        verifyNoInteractions(paypalPaymentService);
    }

    // ==================== Test 6: rawBody byte-for-byte preservation ====================

    @Test
    @DisplayName("T6 — rawBody passed to service byte-for-byte (no deserialization/reformatting)")
    void rawBodyPreserved_byteEqual() throws Exception {
        // A body with unusual but legal JSON: extra spaces, specific key order.
        // If Spring (or the controller) deserializes + reserializes before passing to the service,
        // Jackson may reorder or compact keys — breaking the PayPal HMAC signature.
        String bodyWithSpaces = "{  \"event_type\" :  \"PAYMENT.CAPTURE.COMPLETED\"  , "
                + "\"id\" :  \"WH-002\"  , \"resource\" : {}  }";

        doNothing().when(paypalPaymentService).processWebhookEvent(
                anyString(), any(),
                eq(bodyWithSpaces),  // EXACT same string — no reformatting
                anyString(), anyString(), anyString(), anyString(), anyString());

        mockMvc.perform(post("/api/paypal/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyWithSpaces)
                        .header("paypal-auth-algo", AUTH_ALGO)
                        .header("paypal-cert-url", CERT_URL)
                        .header("paypal-transmission-id", TRANSMISSION_ID)
                        .header("paypal-transmission-sig", TRANSMISSION_SIG)
                        .header("paypal-transmission-time", TRANSMISSION_TIME))
                .andExpect(status().isOk());

        // Verify the exact byte-for-byte string was forwarded.
        verify(paypalPaymentService, times(1)).processWebhookEvent(
                anyString(), any(),
                eq(bodyWithSpaces),  // byte-for-byte — NOT trimmed or pretty-printed
                anyString(), anyString(), anyString(), anyString(), anyString());
    }
}
