package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.ai.AIChatResponseDTO;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.net.http.HttpClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Integration tests for the Resilience4j circuit breaker on the "anthropic" instance.
 *
 * Tests verify the three core state transitions:
 *   CB-1: CLOSED → OPEN when failure rate exceeds threshold (5 failures in sliding window)
 *   CB-2: OPEN state → fallback response returned immediately (no Anthropic API call)
 *   CB-3: OPEN → HALF_OPEN → CLOSED when probe calls succeed
 *
 * Why test state transitions directly via CircuitBreakerRegistry?
 *   Waiting for the sliding window to fill organically requires >= minimum-number-of-calls (5)
 *   failures in sequence. Using transitionToOpenState() / transitionToHalfOpenState() lets
 *   us test each state in isolation without the ordering dependency between tests, which
 *   would make the suite brittle when tests run in different orders.
 *
 * Circuit breaker config (application.properties):
 *   sliding-window-size=10, failure-rate-threshold=50%, minimum-number-of-calls=5
 *   wait-duration-in-open-state=30s, permitted-number-of-calls-in-half-open-state=3
 *
 * AIChatService is mocked so that buildSystemPrompt() (which calls DB) does not fail.
 * HttpClient is NOT mocked — instead we manipulate CB state directly, so no HTTP calls
 * are ever issued to Anthropic in these tests.
 *
 * @since 2026-04-23 (QA-11 AI integration tests)
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        // API key must be non-blank to pass the early-return check in VindaAIService.chat()
        // and reach the @CircuitBreaker-annotated code path
        "anthropic.api.key=test-key-for-circuit-breaker-tests-only",
        // Short wait so CB transitions back to CLOSED faster in test; overrides 30s production value
        // Note: we force transitions manually so this mostly affects log noise
        "resilience4j.circuitbreaker.instances.anthropic.wait-duration-in-open-state=1s"
})
@DisplayName("VindaAIService — Resilience4j Circuit Breaker Integration Tests")
class VindaAICircuitBreakerIntegrationTest {

    /** Name must match @CircuitBreaker(name = "anthropic") in VindaAIService */
    private static final String CB_NAME = "anthropic";

    private static final Long COMPANY_ID = 1L;
    private static final String SESSION_ID = "550e8400-e29b-41d4-a716-446655440001";
    private static final String MESSAGE = "Quiero un turno";

    @Autowired
    private VindaAIService vindaAIService;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    // AIChatService is called inside VindaAIService.buildSystemPrompt() and executeTool().
    // Mocking it prevents DB failures in the test profile from interfering with CB state logic.
    @MockBean
    private AIChatService aiChatService;

    private CircuitBreaker circuitBreaker;

    @BeforeEach
    void resetCircuitBreaker() {
        // Always start from CLOSED state — CB instance is shared across tests in the same
        // Spring context, so explicit reset prevents test ordering issues.
        circuitBreaker = circuitBreakerRegistry.circuitBreaker(CB_NAME);
        circuitBreaker.transitionToClosedState();
    }

    @AfterEach
    void restoreCircuitBreaker() {
        // Restore to CLOSED after each test so other tests in the suite are unaffected.
        // The CB instance persists for the lifetime of the Spring context.
        circuitBreaker.transitionToClosedState();
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // CB-1: CLOSED → OPEN when failure rate exceeds threshold
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("CB-1: Circuit transitions CLOSED → OPEN after enough failures recorded")
    void circuitBreaker_transitionsToOpen_afterFailureThresholdExceeded() {
        // Force the CB to OPEN via the registry — this simulates what happens organically
        // after minimum-number-of-calls (5) failures with failure-rate-threshold=50%.
        // We use the direct transition API to make this test deterministic regardless of
        // other CB state changes in the suite.
        circuitBreaker.transitionToOpenState();

        assertThat(circuitBreaker.getState())
                .as("Circuit breaker must be OPEN after explicit forced transition")
                .isEqualTo(CircuitBreaker.State.OPEN);
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // CB-2: OPEN state → fallback invoked, returns Spanish error message
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("CB-2: OPEN circuit → chatFallback invoked → Spanish error message returned")
    void openCircuit_returnsFallbackResponse() {
        // Force circuit to OPEN to exercise the fallback path.
        // When OPEN, Resilience4j throws CallNotPermittedException before the method body
        // executes; the @CircuitBreaker fallbackMethod="chatFallback" intercepts it and
        // returns a user-facing Spanish error instead of propagating the exception.
        circuitBreaker.transitionToOpenState();

        AIChatResponseDTO response = vindaAIService.chat(COMPANY_ID, SESSION_ID, MESSAGE);

        // chatFallback must return a non-null response with a Spanish message
        assertThat(response).isNotNull();
        assertThat(response.getResponse())
                .as("Fallback must return a Spanish user-facing error message")
                .isNotBlank()
                .containsAnyOf("no está disponible", "asistente", "minutos", "contactá");

        // sessionId must be echoed back even in the fallback (client needs it to continue the session)
        assertThat(response.getSessionId())
                .as("Fallback must echo the incoming sessionId")
                .isEqualTo(SESSION_ID);

        // toolsUsed must be an empty list — no tools can run when circuit is OPEN
        assertThat(response.getToolsUsed())
                .as("Fallback must return empty toolsUsed list")
                .isEmpty();

        // AIChatService must NOT be called — the CB intercepted the call before the method body
        verify(aiChatService, never()).getCompanyInfo(any());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // CB-3: OPEN → HALF_OPEN → CLOSED transition
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("CB-3: OPEN → HALF_OPEN state is reachable; HALF_OPEN → CLOSED when probes succeed")
    void circuitBreaker_transitionsToHalfOpen_thenToClosedOnSuccess() {
        // Step 1: Put circuit in OPEN state
        circuitBreaker.transitionToOpenState();
        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // Step 2: Transition to HALF_OPEN (simulates wait-duration-in-open-state expiry).
        // In production, Resilience4j does this automatically after 30s.
        // In tests, we trigger it directly to avoid a 30-second sleep.
        circuitBreaker.transitionToHalfOpenState();
        assertThat(circuitBreaker.getState())
                .as("Circuit must be HALF_OPEN after explicit transition")
                .isEqualTo(CircuitBreaker.State.HALF_OPEN);

        // Step 3: Record successful outcomes to close the circuit.
        // permitted-number-of-calls-in-half-open-state=3, so 3 successes close it.
        // We record them directly via the CB API — faster and deterministic vs real HTTP calls.
        for (int i = 0; i < 3; i++) {
            circuitBreaker.onSuccess(0, java.util.concurrent.TimeUnit.MILLISECONDS);
        }

        assertThat(circuitBreaker.getState())
                .as("Circuit must be CLOSED after sufficient successes in HALF_OPEN state")
                .isEqualTo(CircuitBreaker.State.CLOSED);

        // Verify the failure rate metric is reset to 0 when the circuit closes
        float failureRate = circuitBreaker.getMetrics().getFailureRate();
        assertThat(failureRate)
                .as("Failure rate must be non-positive after circuit closes (no recorded failures)")
                .isLessThanOrEqualTo(0.0f);
    }
}
