package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Service;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests para la nueva regla "cross-service NO bloquea" en {@link AppointmentGenerationServiceImpl}.
 *
 * <p>Bug reportado por CEO 2026-05-29: con 3 servicios tildados en modo dinámico (A=45/B=60/C=90 min),
 * el segundo y tercer servicio fallaban con "Overlap con turnos ya creados de otro servicio".
 * Causa raíz: {@code detectConflicts} / {@code validateRoomAvailability} /
 * {@code validateProfessionalAvailability} no filtraban por {@code service_id}. Cuando el frontend
 * hacía la call del servicio B después de haber persistido A, los appointments AVAILABLE de A
 * contaban como conflict.</p>
 *
 * <p>Fix: nuevo método helper {@link AppointmentGenerationServiceImpl#isCrossServiceConflict(Appointment, Long)}
 * usado por los 3 detectores. Reglas:</p>
 * <ol>
 *     <li>DTO sin {@code serviceId} (modo clásico) → conflict siempre.</li>
 *     <li>Appointment legacy sin {@code service_id} → conflict (safe default).</li>
 *     <li>Mismo {@code serviceId} → conflict (re-generación).</li>
 *     <li>Distinto {@code serviceId} → NO conflict (slots fantasma de otro servicio).</li>
 * </ol>
 *
 * <p>Se invoca el método privado por reflection. Si la firma cambia, el test falla en setUp con
 * NoSuchMethodException — preferible al riesgo de bypass silencioso si el método se renombrara.</p>
 */
@DisplayName("AppointmentGenerationServiceImpl — cross-service conflict rule (CEO 2026-05-29)")
class AppointmentGenerationCrossServiceTest {

    /**
     * Invoca el método privado {@code isCrossServiceConflict} por reflection.
     *
     * Nota: la instancia del service no necesita estar wired con dependencias porque el método
     * helper solo lee atributos del appointment + el parámetro Long — no llama a repositorios.
     */
    private boolean invokeIsCrossServiceConflict(Appointment apt, Long dtoServiceId) throws Exception {
        // Construct an "empty" instance just to call the private helper. Lombok @RequiredArgsConstructor
        // forces final fields, so we use the no-arg java reflection allocator pattern via
        // Class.getDeclaredConstructor(...).newInstance with all-null args — but Lombok generates
        // the constructor at compile time. Safer: declare method via getDeclaredMethod and invoke on
        // null target IF the method is static. It's NOT static — so we use newInstance via the only
        // generated constructor with nulls.
        AppointmentGenerationServiceImpl instance =
                (AppointmentGenerationServiceImpl) AppointmentGenerationServiceImpl.class
                        .getDeclaredConstructors()[0]
                        .newInstance(new Object[AppointmentGenerationServiceImpl.class.getDeclaredConstructors()[0].getParameterCount()]);

        Method m = AppointmentGenerationServiceImpl.class.getDeclaredMethod(
                "isCrossServiceConflict", Appointment.class, Long.class);
        m.setAccessible(true);
        return (boolean) m.invoke(instance, apt, dtoServiceId);
    }

    private Appointment appointmentWithService(Long serviceId) {
        Appointment apt = Appointment.builder().build();
        if (serviceId != null) {
            Service svc = Service.builder().build();
            svc.setId(serviceId);
            apt.setService(svc);
        }
        return apt;
    }

    @Nested
    @DisplayName("Modo clásico (DTO sin serviceId)")
    class ClassicMode {

        @Test
        @DisplayName("DTO sin serviceId + appointment con servicio → conflict (semántica histórica preservada)")
        void classicMode_alwaysConflict() throws Exception {
            Appointment apt = appointmentWithService(42L);
            // dtoServiceId = null → modo clásico
            assertThat(invokeIsCrossServiceConflict(apt, null)).isTrue();
        }

        @Test
        @DisplayName("DTO sin serviceId + appointment sin servicio → conflict")
        void classicMode_legacyAppointment_conflict() throws Exception {
            Appointment apt = appointmentWithService(null);
            assertThat(invokeIsCrossServiceConflict(apt, null)).isTrue();
        }
    }

    @Nested
    @DisplayName("Modo dinámico (DTO con serviceId)")
    class DynamicMode {

        @Test
        @DisplayName("Mismo serviceId → conflict (re-generación idempotente sin forceOverwrite falla)")
        void sameService_conflict() throws Exception {
            Appointment apt = appointmentWithService(7L);
            assertThat(invokeIsCrossServiceConflict(apt, 7L)).isTrue();
        }

        @Test
        @DisplayName("CEO 2026-05-29: serviceId distinto → NO conflict (multi-servicio coexiste en mismo room+slot)")
        void differentService_noConflict() throws Exception {
            Appointment apt = appointmentWithService(7L);
            // DTO entrante pide servicio B (id=8), appointment existente es servicio A (id=7)
            // → NO conflict — caso del bug: A 45min y B 60min deben coexistir.
            assertThat(invokeIsCrossServiceConflict(apt, 8L)).isFalse();
        }

        @Test
        @DisplayName("Servicio C en presencia de A — tercer servicio del bug original")
        void thirdService_noConflict() throws Exception {
            Appointment apt = appointmentWithService(7L); // servicio A
            // DTO pide servicio C (id=9) — el bug también afectaba al 3er servicio.
            assertThat(invokeIsCrossServiceConflict(apt, 9L)).isFalse();
        }

        @Test
        @DisplayName("Legacy appointment sin serviceId + DTO con serviceId → conflict (safe default)")
        void legacyAppointment_dtoWithService_conflict() throws Exception {
            // Pre-V17 appointments sin service_id en DB: no podemos distinguir el servicio, así que
            // tratamos como conflict para evitar overbooking. Es el comportamiento safe.
            Appointment apt = appointmentWithService(null);
            assertThat(invokeIsCrossServiceConflict(apt, 8L)).isTrue();
        }
    }

    @Nested
    @DisplayName("Casos límite")
    class EdgeCases {

        @Test
        @DisplayName("Ambos null → conflict (modo clásico + legacy)")
        void bothNull_conflict() throws Exception {
            Appointment apt = appointmentWithService(null);
            assertThat(invokeIsCrossServiceConflict(apt, null)).isTrue();
        }

        @Test
        @DisplayName("Mismo serviceId con Long.equals (autoboxing): test específico para evitar regresión NPE")
        void sameServiceId_autoboxing() throws Exception {
            Appointment apt = appointmentWithService(1000L);
            // 1000L > 127 evita el cache de autoboxing de Long — fuerza Long.equals().
            assertThat(invokeIsCrossServiceConflict(apt, 1000L)).isTrue();
            assertThat(invokeIsCrossServiceConflict(apt, 1001L)).isFalse();
        }
    }
}
