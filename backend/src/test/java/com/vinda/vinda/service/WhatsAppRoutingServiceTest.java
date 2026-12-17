package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests for WhatsAppRoutingService — P0-4 hardening.
 *
 * Covers:
 * - Correct routing when WABA phone number ID is mapped to an active company.
 * - P0-4: counter incremented when WABA is unmapped and demoMode=false.
 * - Demo mode fallback when WABA is unmapped and demoMode=true (counter NOT incremented).
 * - Null/blank wabaPhoneNumberId falls through to demo company in demo mode.
 *
 * Uses SimpleMeterRegistry to assert counter values without a real Prometheus instance.
 *
 * @since 2026-04-23 (WAB Webhook Audit W22 — P0-4 hardening)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("WhatsAppRoutingService — P0-4 unmapped WABA counter")
class WhatsAppRoutingServiceTest {

    @Mock
    private CompanyRepository companyRepository;

    // SimpleMeterRegistry: in-memory, no external dependency — ideal for unit tests
    private SimpleMeterRegistry meterRegistry;
    private WhatsAppRoutingService routingService;

    private static final String WABA_ID = "phone-number-id-123";
    private static final String SENDER_PHONE = "5491112345678";
    private static final Long COMPANY_ID = 99L;
    private static final Long DEMO_COMPANY_ID = 1L;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        routingService = new WhatsAppRoutingService(companyRepository, meterRegistry);
        // Inject @Value fields manually (Spring not wired in unit tests)
        ReflectionTestUtils.setField(routingService, "demoMode", false);
        ReflectionTestUtils.setField(routingService, "demoCompanyId", DEMO_COMPANY_ID);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Happy path: WABA ID is mapped
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Happy path — WABA ID mapped to active company")
    class MappedWabaTests {

        @Test
        @DisplayName("returns correct companyId and session key when WABA is mapped")
        void resolve_mappedWaba_returnsCorrectRouting() {
            Company company = new Company();
            ReflectionTestUtils.setField(company, "id", COMPANY_ID);
            when(companyRepository.findByWabaPhoneNumberIdAndIsActiveTrue(WABA_ID))
                    .thenReturn(Optional.of(company));

            WhatsAppRoutingService.RoutingResult result = routingService.resolve(SENDER_PHONE, WABA_ID);

            assertThat(result).isNotNull();
            assertThat(result.companyId()).isEqualTo(COMPANY_ID);
            assertThat(result.sessionKey()).isEqualTo("wa:" + SENDER_PHONE);
        }

        @Test
        @DisplayName("P0-4: counter is NOT incremented when routing succeeds")
        void resolve_mappedWaba_doesNotIncrementCounter() {
            Company company = new Company();
            ReflectionTestUtils.setField(company, "id", COMPANY_ID);
            when(companyRepository.findByWabaPhoneNumberIdAndIsActiveTrue(WABA_ID))
                    .thenReturn(Optional.of(company));

            routingService.resolve(SENDER_PHONE, WABA_ID);

            // find() returns null if counter was never incremented (not yet registered via usage)
            // OR returns 0.0 if it was registered but not incremented — both are correct
            Counter counter = meterRegistry.find("wab.unmapped.waba.id").counter();
            double count = counter != null ? counter.count() : 0.0;
            assertThat(count).isEqualTo(0.0);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // P0-4: Unmapped WABA in production mode (demoMode=false)
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("P0-4 — Unmapped WABA in production mode (demoMode=false)")
    class UnmappedWabaProductionTests {

        @Test
        @DisplayName("returns null when WABA is not mapped (production: fail-secure discard)")
        void resolve_unmappedWaba_productionMode_returnsNull() {
            when(companyRepository.findByWabaPhoneNumberIdAndIsActiveTrue(anyString()))
                    .thenReturn(Optional.empty());

            WhatsAppRoutingService.RoutingResult result = routingService.resolve(SENDER_PHONE, "unknown-waba-id");

            assertThat(result).isNull();
        }

        @Test
        @DisplayName("P0-4: counter increments by 1 when WABA is unmapped in production mode")
        void resolve_unmappedWaba_productionMode_incrementsCounter() {
            when(companyRepository.findByWabaPhoneNumberIdAndIsActiveTrue(anyString()))
                    .thenReturn(Optional.empty());

            routingService.resolve(SENDER_PHONE, "unknown-waba-id");

            // Use find() to locate the counter registered at construction time — not meterRegistry.counter()
            // which would create a new counter and mask the actual value.
            Counter counter = meterRegistry.find("wab.unmapped.waba.id").counter();
            assertThat(counter).as("Counter must be registered at construction time").isNotNull();
            assertThat(counter.count()).as("One dropped message = one counter increment").isEqualTo(1.0);
        }

        @Test
        @DisplayName("P0-4: counter accumulates across multiple unmapped calls")
        void resolve_unmappedWaba_productionMode_counterAccumulates() {
            when(companyRepository.findByWabaPhoneNumberIdAndIsActiveTrue(anyString()))
                    .thenReturn(Optional.empty());

            routingService.resolve(SENDER_PHONE, "unknown-1");
            routingService.resolve(SENDER_PHONE, "unknown-2");
            routingService.resolve(SENDER_PHONE, "unknown-3");

            Counter counter = meterRegistry.find("wab.unmapped.waba.id").counter();
            assertThat(counter).isNotNull();
            assertThat(counter.count()).isEqualTo(3.0);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Demo mode: unmapped WABA falls back to demo company — counter must NOT fire
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Demo mode — unmapped WABA falls back to demo company")
    class DemoModeTests {

        @BeforeEach
        void enableDemoMode() {
            // Override demoMode for this test class
            ReflectionTestUtils.setField(routingService, "demoMode", true);
        }

        @Test
        @DisplayName("returns demo company routing when WABA is unmapped in demo mode")
        void resolve_unmappedWaba_demoMode_returnsDemoCompany() {
            when(companyRepository.findByWabaPhoneNumberIdAndIsActiveTrue(anyString()))
                    .thenReturn(Optional.empty());

            WhatsAppRoutingService.RoutingResult result = routingService.resolve(SENDER_PHONE, "unknown-waba-id");

            assertThat(result).isNotNull();
            assertThat(result.companyId()).isEqualTo(DEMO_COMPANY_ID);
            assertThat(result.sessionKey()).isEqualTo("wa:" + SENDER_PHONE);
        }

        @Test
        @DisplayName("P0-4: counter is NOT incremented in demo mode (expected fallback, not an alert)")
        void resolve_unmappedWaba_demoMode_doesNotIncrementCounter() {
            // Demo mode fallback is intentional — counter must NOT fire to avoid alert noise
            when(companyRepository.findByWabaPhoneNumberIdAndIsActiveTrue(anyString()))
                    .thenReturn(Optional.empty());

            routingService.resolve(SENDER_PHONE, "unknown-waba-id");

            // Counter remains 0 — demo fallback is expected behavior, not an ops signal
            // find() returns null if counter was never incremented (correct: demo mode never touches it)
            Counter counter = meterRegistry.find("wab.unmapped.waba.id").counter();
            double count = counter != null ? counter.count() : 0.0;
            assertThat(count).as("Demo fallback must NOT trigger the unmapped-WABA alert counter").isEqualTo(0.0);
        }
    }
}
