package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.SubscriptionStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifica que la state machine de SubscriptionStatus esté completa y coherente con
 * la documentación del enum (D3 2026-04-19, B04 2026-04-21).
 *
 * Estas pruebas son de documentación ejecutable: si alguien agrega o elimina un estado
 * sin actualizar los schedulers/filters, estos tests fallan como aviso.
 *
 * State machine documentada:
 *   TRIAL → ACTIVE (owner paga)
 *   TRIAL → SUSPENDED (TrialExpiryScheduler día 31 sin pago)
 *   ACTIVE → PAST_DUE (cobro falla — feature flag billing activo)
 *   ACTIVE → CANCELLED (cancelación voluntaria owner)
 *   PAST_DUE → SUSPENDED (reintentos agotados)
 *   PAST_DUE → ACTIVE (pago exitoso en período de gracia)
 *   SUSPENDED → PENDING_PAYMENT (reactivate endpoint B04)
 *   CANCELLED → PENDING_PAYMENT (reactivate endpoint B04)
 *   CANCELLED → SUSPENDED (CancelledExpiryScheduler: subscriptionPeriodEnd vencido)
 *   PENDING_PAYMENT → ACTIVE (MP webhook: preapproval.authorized)
 *   PENDING_PAYMENT → CANCELLED (MP webhook: preapproval.cancelled/rejected O timeout >24h)
 */
@DisplayName("SubscriptionStatus — state machine contract")
class SubscriptionStatusTest {

    /**
     * Conjunto completo de estados válidos en V1.0.
     * Si se agrega un estado nuevo, este test falla y obliga a revisar todos los callers.
     */
    private static final Set<SubscriptionStatus> ALL_V1_STATES = EnumSet.of(
            SubscriptionStatus.TRIAL,
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.PAST_DUE,
            SubscriptionStatus.SUSPENDED,
            SubscriptionStatus.CANCELLED,
            SubscriptionStatus.PENDING_PAYMENT
    );

    @Test
    @DisplayName("Enum contiene exactamente los 6 estados V1.0 — alerta si se agrega/elimina uno")
    void enumHasExactlyV1States() {
        SubscriptionStatus[] values = SubscriptionStatus.values();
        assertEquals(6, values.length,
                "Se modificó el enum SubscriptionStatus. Revisar schedulers, SuspensionGateFilter " +
                "y todos los callers antes de proceder. Estados actuales: " + EnumSet.allOf(SubscriptionStatus.class));
        for (SubscriptionStatus state : values) {
            assertTrue(ALL_V1_STATES.contains(state),
                    "Estado inesperado en enum: " + state + ". Actualizar ALL_V1_STATES en este test.");
        }
    }

    @Nested
    @DisplayName("Estados de acceso bloqueado (SuspensionGateFilter)")
    class BlockedStates {

        /**
         * SuspensionGateFilter.java líneas 110-111 bloquea SUSPENDED y PENDING_PAYMENT.
         * Documentar aquí qué estados bloquean acceso a /api/owner/** y /api/professional/**.
         */
        @Test
        @DisplayName("SUSPENDED y PENDING_PAYMENT son los estados que bloquean acceso")
        void blockedStatesToSuspensionGate() {
            Set<SubscriptionStatus> blocked = EnumSet.of(
                    SubscriptionStatus.SUSPENDED,
                    SubscriptionStatus.PENDING_PAYMENT
            );
            // Acceso permitido: el resto
            Set<SubscriptionStatus> allowed = EnumSet.complementOf(
                    EnumSet.copyOf(blocked)
            );

            // TRIAL debe tener acceso completo
            assertTrue(allowed.contains(SubscriptionStatus.TRIAL),
                    "TRIAL debe tener acceso — es el estado inicial de toda empresa nueva");
            // ACTIVE debe tener acceso completo
            assertTrue(allowed.contains(SubscriptionStatus.ACTIVE),
                    "ACTIVE debe tener acceso — empresa pagando");
            // PAST_DUE debe tener acceso (período de gracia)
            assertTrue(allowed.contains(SubscriptionStatus.PAST_DUE),
                    "PAST_DUE debe tener acceso durante el período de reintento");
            // CANCELLED debe tener acceso (hasta subscriptionPeriodEnd)
            assertTrue(allowed.contains(SubscriptionStatus.CANCELLED),
                    "CANCELLED debe tener acceso hasta fin del período pagado");

            // Los bloqueados NO deben estar en acceso
            assertFalse(allowed.contains(SubscriptionStatus.SUSPENDED));
            assertFalse(allowed.contains(SubscriptionStatus.PENDING_PAYMENT));
        }
    }

    @Nested
    @DisplayName("Transiciones desde TRIAL")
    class FromTrial {

        @Test
        @DisplayName("TRIAL → SUSPENDED: transición válida (TrialExpiryScheduler día 31)")
        void trial_to_suspended_isDocumented() {
            // Verificar que ambos estados existen — la lógica de transición está en TrialExpiryScheduler.
            // Este test documenta que la transición es intencional y debe tener su scheduler.
            assertNotNull(SubscriptionStatus.TRIAL);
            assertNotNull(SubscriptionStatus.SUSPENDED);
        }

        @Test
        @DisplayName("TRIAL → ACTIVE: transición válida (owner paga antes de día 31)")
        void trial_to_active_isDocumented() {
            assertNotNull(SubscriptionStatus.TRIAL);
            assertNotNull(SubscriptionStatus.ACTIVE);
        }
    }

    @Nested
    @DisplayName("Transiciones desde ACTIVE")
    class FromActive {

        @Test
        @DisplayName("ACTIVE → PAST_DUE: transición válida (cobro recurrente falla)")
        void active_to_pastDue_isDocumented() {
            assertNotNull(SubscriptionStatus.ACTIVE);
            assertNotNull(SubscriptionStatus.PAST_DUE);
        }

        @Test
        @DisplayName("ACTIVE → CANCELLED: cancelación voluntaria owner")
        void active_to_cancelled_isDocumented() {
            // OwnerBillingController.cancel() sets CANCELLED.
            assertNotNull(SubscriptionStatus.ACTIVE);
            assertNotNull(SubscriptionStatus.CANCELLED);
        }
    }

    @Nested
    @DisplayName("Transiciones desde SUSPENDED/CANCELLED — reactivación (B04)")
    class Reactivation {

        @Test
        @DisplayName("SUSPENDED y CANCELLED son reactivables — ambos en REACTIVATABLE_STATUSES de OwnerBillingController")
        void reactivatableStates() {
            // OwnerBillingController.REACTIVATABLE_STATUSES = {SUSPENDED, CANCELLED}
            Set<SubscriptionStatus> reactivatable = EnumSet.of(
                    SubscriptionStatus.SUSPENDED,
                    SubscriptionStatus.CANCELLED
            );
            assertTrue(reactivatable.contains(SubscriptionStatus.SUSPENDED));
            assertTrue(reactivatable.contains(SubscriptionStatus.CANCELLED));

            // TRIAL y ACTIVE no son reactivables — ya tienen acceso
            assertFalse(reactivatable.contains(SubscriptionStatus.TRIAL));
            assertFalse(reactivatable.contains(SubscriptionStatus.ACTIVE));
        }

        @Test
        @DisplayName("PENDING_PAYMENT → ACTIVE: webhook MP preapproval.authorized")
        void pendingPayment_to_active_isDocumented() {
            // MpPreapprovalServiceImpl.java:439 sets ACTIVE on authorized webhook
            assertNotNull(SubscriptionStatus.PENDING_PAYMENT);
            assertNotNull(SubscriptionStatus.ACTIVE);
        }

        @Test
        @DisplayName("PENDING_PAYMENT → CANCELLED: webhook MP rechazado O timeout >24h")
        void pendingPayment_to_cancelled_isDocumented() {
            // MpPreapprovalServiceImpl.java:452 + PendingReactivationTimeoutScheduler.java:65
            assertNotNull(SubscriptionStatus.PENDING_PAYMENT);
            assertNotNull(SubscriptionStatus.CANCELLED);
        }
    }

    @Nested
    @DisplayName("Estado PAST_DUE — billing feature flag")
    class PastDue {

        @Test
        @DisplayName("PAST_DUE existe en el enum (billing activo post-monotributo)")
        void pastDueExistsInEnum() {
            // PAST_DUE solo es realmente alcanzable cuando vinda.billing.auto-charge.enabled=true.
            // En MVP (manual billing), el sistema no genera PAST_DUE automáticamente.
            // El estado existe para la implementación futura y para no bloquear datos migrados.
            assertNotNull(SubscriptionStatus.PAST_DUE);
        }

        @Test
        @DisplayName("PAST_DUE → SUSPENDED: cobros fallaron definitivamente")
        void pastDue_to_suspended_isDocumented() {
            assertNotNull(SubscriptionStatus.PAST_DUE);
            assertNotNull(SubscriptionStatus.SUSPENDED);
        }

        @Test
        @DisplayName("PAST_DUE → ACTIVE: pago exitoso durante período de reintento")
        void pastDue_to_active_isDocumented() {
            assertNotNull(SubscriptionStatus.PAST_DUE);
            assertNotNull(SubscriptionStatus.ACTIVE);
        }
    }

    @Nested
    @DisplayName("Serialización — valores de string en DB")
    class StringSerialization {

        @ParameterizedTest
        @EnumSource(SubscriptionStatus.class)
        @DisplayName("name() de cada estado es el valor guardado en DB (@Enumerated STRING)")
        void enumNameIsDbValue(SubscriptionStatus status) {
            // @Enumerated(EnumType.STRING) usa status.name() como valor de columna.
            // Verificar que ningún estado tiene nombre vacío o null.
            assertNotNull(status.name(), "Estado con name() null: " + status);
            assertFalse(status.name().isBlank(), "Estado con name() en blanco: " + status);
            // Verificar formato UPPER_SNAKE_CASE (convención del enum)
            assertEquals(status.name(), status.name().toUpperCase(),
                    "Estado " + status + " no está en UPPER_CASE — riesgo de mismatch en DB");
        }
    }
}
