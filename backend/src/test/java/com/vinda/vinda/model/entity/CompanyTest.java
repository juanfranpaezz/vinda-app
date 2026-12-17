package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.BillingCycle;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests unitarios para Company entity domain logic.
 *
 * Verifica métodos de comportamiento de dominio que impactan scheduling,
 * booking flow y acceso público.
 */
@DisplayName("Company Entity")
class CompanyTest {

    private Company.CompanyBuilder baseCompany() {
        return Company.builder()
                .id(1L)
                .name("Test Company")
                .isActive(true)
                .isTemporarilyClosed(false)
                .minHoursBeforeBooking(24)
                .allowEmergencyBooking(false)
                .emergencySurcharge(BigDecimal.ZERO)
                .emergencyAutoApprove(false)
                .minProfessionalsRequired(1);
    }

    @Nested
    @DisplayName("isAcceptingBookings()")
    class IsAcceptingBookings {

        @Test
        @DisplayName("Activa y abierta → acepta bookings")
        void activeAndOpen_acceptsBookings() {
            Company company = baseCompany().isActive(true).isTemporarilyClosed(false).build();
            assertTrue(company.isAcceptingBookings());
        }

        @Test
        @DisplayName("Inactiva → no acepta bookings")
        void inactive_rejectsBookings() {
            Company company = baseCompany().isActive(false).isTemporarilyClosed(false).build();
            assertFalse(company.isAcceptingBookings());
        }

        @Test
        @DisplayName("Cerrada temporalmente → no acepta bookings")
        void temporarilyClosed_rejectsBookings() {
            Company company = baseCompany().isActive(true).isTemporarilyClosed(true).build();
            assertFalse(company.isAcceptingBookings());
        }

        @Test
        @DisplayName("Inactiva Y cerrada → no acepta bookings")
        void inactiveAndClosed_rejectsBookings() {
            Company company = baseCompany().isActive(false).isTemporarilyClosed(true).build();
            assertFalse(company.isAcceptingBookings());
        }
    }

    @Nested
    @DisplayName("isEmergencyBooking()")
    class IsEmergencyBooking {

        @Test
        @DisplayName("Turno en < minHours → es emergencia")
        void withinMinHours_isEmergency() {
            Company company = baseCompany().minHoursBeforeBooking(24).build();
            LocalDateTime appointment = LocalDateTime.now().plusHours(12);
            assertTrue(company.isEmergencyBooking(appointment));
        }

        @Test
        @DisplayName("Turno en > minHours → no es emergencia")
        void beyondMinHours_notEmergency() {
            Company company = baseCompany().minHoursBeforeBooking(24).build();
            LocalDateTime appointment = LocalDateTime.now().plusHours(48);
            assertFalse(company.isEmergencyBooking(appointment));
        }

        @Test
        @DisplayName("minHoursBeforeBooking=0 → nunca es emergencia")
        void zeroMinHours_neverEmergency() {
            Company company = baseCompany().minHoursBeforeBooking(0).build();
            LocalDateTime appointment = LocalDateTime.now().plusMinutes(30);
            assertFalse(company.isEmergencyBooking(appointment));
        }

        @Test
        @DisplayName("appointmentStart=null → no es emergencia")
        void nullAppointment_notEmergency() {
            Company company = baseCompany().minHoursBeforeBooking(24).build();
            assertFalse(company.isEmergencyBooking(null));
        }

        @Test
        @DisplayName("minHoursBeforeBooking=null → no es emergencia")
        void nullMinHours_notEmergency() {
            Company company = baseCompany().minHoursBeforeBooking(null).build();
            assertFalse(company.isEmergencyBooking(LocalDateTime.now().plusHours(1)));
        }
    }

    @Nested
    @DisplayName("requiresProfessional()")
    class RequiresProfessional {

        @Test
        @DisplayName("minProfRequired=1 → requiere profesional")
        void oneRequired_true() {
            Company company = baseCompany().minProfessionalsRequired(1).build();
            assertTrue(company.requiresProfessional());
        }

        @Test
        @DisplayName("minProfRequired=0 → no requiere (space rental)")
        void zeroRequired_false() {
            Company company = baseCompany().minProfessionalsRequired(0).build();
            assertFalse(company.requiresProfessional());
        }

        @Test
        @DisplayName("minProfRequired=2 → requiere (colaborativo)")
        void twoRequired_true() {
            Company company = baseCompany().minProfessionalsRequired(2).build();
            assertTrue(company.requiresProfessional());
        }

        @Test
        @DisplayName("minProfRequired=null → no requiere")
        void nullRequired_false() {
            Company company = baseCompany().minProfessionalsRequired(null).build();
            assertFalse(company.requiresProfessional());
        }
    }

    @Nested
    @DisplayName("Emergency config helpers")
    class EmergencyHelpers {

        @Test
        @DisplayName("hasEmergencySurcharge: >0 → true")
        void hasSurcharge() {
            Company company = baseCompany().emergencySurcharge(new BigDecimal("500")).build();
            assertTrue(company.hasEmergencySurcharge());
        }

        @Test
        @DisplayName("hasEmergencySurcharge: 0 → false")
        void noSurcharge() {
            Company company = baseCompany().emergencySurcharge(BigDecimal.ZERO).build();
            assertFalse(company.hasEmergencySurcharge());
        }

        @Test
        @DisplayName("hasEmergencySurcharge: null → false")
        void nullSurcharge() {
            Company company = baseCompany().emergencySurcharge(null).build();
            assertFalse(company.hasEmergencySurcharge());
        }

        @Test
        @DisplayName("autoApprovesEmergencies: true → true")
        void autoApproveTrue() {
            Company company = baseCompany().emergencyAutoApprove(true).build();
            assertTrue(company.autoApprovesEmergencies());
        }

        @Test
        @DisplayName("autoApprovesEmergencies: false → false")
        void autoApproveFalse() {
            Company company = baseCompany().emergencyAutoApprove(false).build();
            assertFalse(company.autoApprovesEmergencies());
        }
    }

    @Nested
    @DisplayName("validateBookingWindow() — R13")
    class ValidateBookingWindow {

        @ParameterizedTest
        @CsvSource({
                "24, 1",     // 1 day < ceil(24/24)=1 → borderline OK (1 >= 1)
                "24, 7",     // 7 days >= 1 day → OK
                "48, 2",     // 2 days >= ceil(48/24)=2 → OK
                "168, 7",    // 7 days >= ceil(168/24)=7 → OK
                "0, 1",      // 0 hours → 0 days → 1 >= 0 → OK
        })
        @DisplayName("Combinaciones válidas de booking window")
        void validCombinations(int minHours, int maxDays) {
            Company company = baseCompany()
                    .minHoursBeforeBooking(minHours)
                    .maxDaysBeforeBooking(maxDays)
                    .build();

            assertDoesNotThrow(company::validateBookingWindow);
        }

        @ParameterizedTest
        @CsvSource({
                "48, 1",     // 1 day < ceil(48/24)=2 → INVALID
                "72, 2",     // 2 days < ceil(72/24)=3 → INVALID
                "168, 5",    // 5 days < ceil(168/24)=7 → INVALID
        })
        @DisplayName("Combinaciones inválidas de booking window → excepción")
        void invalidCombinations(int minHours, int maxDays) {
            Company company = baseCompany()
                    .minHoursBeforeBooking(minHours)
                    .maxDaysBeforeBooking(maxDays)
                    .build();

            assertThrows(IllegalArgumentException.class, company::validateBookingWindow);
        }

        @Test
        @DisplayName("maxDaysBeforeBooking=null (sin límite) → siempre OK")
        void nullMaxDays_alwaysValid() {
            Company company = baseCompany()
                    .minHoursBeforeBooking(168)
                    .maxDaysBeforeBooking(null)
                    .build();

            assertDoesNotThrow(company::validateBookingWindow);
        }

        @Test
        @DisplayName("minHoursBeforeBooking=null → no valida")
        void nullMinHours_noValidation() {
            Company company = baseCompany()
                    .minHoursBeforeBooking(null)
                    .maxDaysBeforeBooking(1)
                    .build();

            assertDoesNotThrow(company::validateBookingWindow);
        }
    }

    // ==================== WAB LIMIT — effectiveWabLimit() =======================

    @Nested
    @DisplayName("effectiveWabLimit() — override manual vs default plan")
    class EffectiveWabLimit {

        @Test
        @DisplayName("Sin override manual → usa límite del plan (argumento)")
        void noOverride_usesPlanLimit() {
            Company company = baseCompany().build(); // wabSessionsLimitCurrentMonth = null by default
            assertEquals(100, company.effectiveWabLimit(100));
        }

        @Test
        @DisplayName("Con override manual → usa override en lugar del plan")
        void withOverride_usesOverride() {
            Company company = baseCompany().wabSessionsLimitCurrentMonth(500).build();
            // Override 500 tiene prioridad sobre el límite del plan 100
            assertEquals(500, company.effectiveWabLimit(100));
        }

        @Test
        @DisplayName("Override=0 → retorna 0 (admin bloqueó WAB para este negocio)")
        void overrideZero_returnsZero() {
            // Override explícito a 0 = admin deshabilitó WAB para este negocio
            Company company = baseCompany().wabSessionsLimitCurrentMonth(0).build();
            assertEquals(0, company.effectiveWabLimit(100));
        }

        @Test
        @DisplayName("Override=null → usa plan limit (equivalente a sin override)")
        void overrideNull_usesPlanLimit() {
            Company company = baseCompany().wabSessionsLimitCurrentMonth(null).build();
            assertEquals(50, company.effectiveWabLimit(50));
        }
    }

    // ==================== PRICING V4 — D6.1 (2026-04-28) =======================

    @Nested
    @DisplayName("Pricing V4 — defaults + getters de campos nuevos (D6.1)")
    class PricingV4Defaults {

        @Test
        @DisplayName("Default subscriptionPlan = ESENCIAL (Pricing V4 piso)")
        void defaultSubscriptionPlan_isEsencial() {
            Company c = baseCompany().build();
            assertEquals(SubscriptionPlan.ESENCIAL, c.getSubscriptionPlan());
        }

        @Test
        @DisplayName("Default subscriptionStatus = TRIAL (toda empresa nueva arranca en trial)")
        void defaultSubscriptionStatus_isTrial() {
            Company c = baseCompany().build();
            assertEquals(SubscriptionStatus.TRIAL, c.getSubscriptionStatus());
        }

        @Test
        @DisplayName("Default billingCycle = MONTHLY (Bloque I-A 2026-04-27)")
        void defaultBillingCycle_isMonthly() {
            Company c = baseCompany().build();
            assertEquals(BillingCycle.MONTHLY, c.getBillingCycle());
        }

        @Test
        @DisplayName("billingCycle override a ANNUAL persiste")
        void billingCycle_canBeOverridden() {
            Company c = baseCompany().billingCycle(BillingCycle.ANNUAL).build();
            assertEquals(BillingCycle.ANNUAL, c.getBillingCycle());
        }

        @Test
        @DisplayName("planSelectedAt arranca null hasta que se complete wizard / changePlan")
        void planSelectedAt_defaultsNull() {
            Company c = baseCompany().build();
            assertNull(c.getPlanSelectedAt());
        }

        @Test
        @DisplayName("planSelectedAt setteado en builder se persiste")
        void planSelectedAt_canBeSet() {
            LocalDateTime now = LocalDateTime.now();
            Company c = baseCompany().planSelectedAt(now).build();
            assertEquals(now, c.getPlanSelectedAt());
        }

        @Test
        @DisplayName("Wizard signup metadata: sucursalCount/salasCount/profesCount default null")
        void signupMetadata_defaultsNull() {
            Company c = baseCompany().build();
            assertNull(c.getSucursalCountAtSignup());
            assertNull(c.getSalasCountAtSignup());
            assertNull(c.getProfesCountAtSignup());
        }

        @Test
        @DisplayName("Wizard signup metadata: campos persisten cuando se setean")
        void signupMetadata_persists() {
            Company c = baseCompany()
                    .sucursalCountAtSignup(2)
                    .salasCountAtSignup(5)
                    .profesCountAtSignup(8)
                    .build();
            assertEquals(2, c.getSucursalCountAtSignup());
            assertEquals(5, c.getSalasCountAtSignup());
            assertEquals(8, c.getProfesCountAtSignup());
        }

        @Test
        @DisplayName("onboardingMetadataJson default null, persiste cuando se asigna JSON")
        void onboardingMetadata_persists() {
            Company c = baseCompany().build();
            assertNull(c.getOnboardingMetadataJson());

            String json = "{\"deducedPlan\":\"ASISTENTE\",\"selectedPlan\":\"OFICINA\"}";
            Company c2 = baseCompany().onboardingMetadataJson(json).build();
            assertEquals(json, c2.getOnboardingMetadataJson());
        }

        @Test
        @DisplayName("capacityLimitsOverrideJson default null (admin override only)")
        void capacityLimitsOverride_defaultsNull() {
            Company c = baseCompany().build();
            assertNull(c.getCapacityLimitsOverrideJson());
        }

        @Test
        @DisplayName("capacityLimitsOverrideJson persiste cuando se asigna")
        void capacityLimitsOverride_persists() {
            String override = "{\"maxProfessionals\": 25}";
            Company c = baseCompany().capacityLimitsOverrideJson(override).build();
            assertEquals(override, c.getCapacityLimitsOverrideJson());
        }
    }

    // ==================== FIX F-06 (Agent C2 2026-05-22) =======================

    /**
     * Tests para @Size + @Pattern en coordinatorName.
     * Verifica que Bean Validation rechace nombres demasiado largos o con CRLF
     * (mitigación parcial PENTEST-OFF-07: header injection en subject de email).
     */
    @Nested
    @DisplayName("coordinatorName @Size + @Pattern (FIX F-06)")
    class CoordinatorNameValidation {

        private jakarta.validation.Validator validator;

        @org.junit.jupiter.api.BeforeEach
        void setupValidator() {
            // Construir un Validator standalone (no requiere SpringBootTest)
            try (jakarta.validation.ValidatorFactory factory =
                         jakarta.validation.Validation.buildDefaultValidatorFactory()) {
                validator = factory.getValidator();
            }
        }

        @Test
        @DisplayName("coordinatorName 100 chars exactos → válido")
        void coordinatorName_100chars_valid() {
            String name = "A".repeat(100);
            Company c = baseCompany().coordinatorName(name).build();
            java.util.Set<jakarta.validation.ConstraintViolation<Company>> violations =
                    validator.validateProperty(c, "coordinatorName");
            assertTrue(violations.isEmpty(),
                    () -> "Esperaba sin violaciones, pero salió: " + violations);
        }

        @Test
        @DisplayName("coordinatorName 101 chars → @Size violation")
        void coordinatorName_101chars_invalid() {
            String name = "A".repeat(101);
            Company c = baseCompany().coordinatorName(name).build();
            java.util.Set<jakarta.validation.ConstraintViolation<Company>> violations =
                    validator.validateProperty(c, "coordinatorName");
            assertFalse(violations.isEmpty(), "Esperaba @Size violation por >100 chars");
            // Confirmar que el mensaje viene de @Size (no de otra anotación)
            boolean hasSizeViolation = violations.stream()
                    .anyMatch(v -> v.getMessage().contains("100 caracteres"));
            assertTrue(hasSizeViolation, "Esperaba @Size violation con mensaje de caracteres");
        }

        @Test
        @DisplayName("coordinatorName con \\n → @Pattern violation (CRLF rechazado)")
        void coordinatorName_newline_invalid() {
            Company c = baseCompany().coordinatorName("Andy\nBcc:atacante@evil.com").build();
            java.util.Set<jakarta.validation.ConstraintViolation<Company>> violations =
                    validator.validateProperty(c, "coordinatorName");
            assertFalse(violations.isEmpty(), "Esperaba @Pattern violation por \\n");
            boolean hasPatternViolation = violations.stream()
                    .anyMatch(v -> v.getMessage().contains("saltos de línea"));
            assertTrue(hasPatternViolation, "Esperaba @Pattern violation con mensaje de saltos de línea");
        }

        @Test
        @DisplayName("coordinatorName con \\r\\n (CRLF clásico) → @Pattern violation")
        void coordinatorName_crlf_invalid() {
            Company c = baseCompany().coordinatorName("Andy\r\nBcc:atacante@evil.com").build();
            java.util.Set<jakarta.validation.ConstraintViolation<Company>> violations =
                    validator.validateProperty(c, "coordinatorName");
            assertFalse(violations.isEmpty(), "Esperaba @Pattern violation por \\r\\n");
        }

        @Test
        @DisplayName("coordinatorName nombre normal (Andy García) → válido")
        void coordinatorName_normal_valid() {
            Company c = baseCompany().coordinatorName("Andy García").build();
            java.util.Set<jakarta.validation.ConstraintViolation<Company>> violations =
                    validator.validateProperty(c, "coordinatorName");
            assertTrue(violations.isEmpty(),
                    () -> "Esperaba sin violaciones, pero salió: " + violations);
        }

        @Test
        @DisplayName("coordinatorName null → válido (campo opcional)")
        void coordinatorName_null_valid() {
            Company c = baseCompany().coordinatorName(null).build();
            java.util.Set<jakarta.validation.ConstraintViolation<Company>> violations =
                    validator.validateProperty(c, "coordinatorName");
            assertTrue(violations.isEmpty());
        }
    }
}
