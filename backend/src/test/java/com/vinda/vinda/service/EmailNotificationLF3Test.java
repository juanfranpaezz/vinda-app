package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.notification.template.DepositPaymentSuccessEmailTemplate;
import com.vinda.vinda.service.notification.template.RemainingPaymentFailedClientEmailTemplate;
import com.vinda.vinda.service.notification.template.RemainingPaymentFailedOwnerEmailTemplate;
import com.vinda.vinda.service.notification.template.RemainingPaymentSuccessEmailTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LF-3 (2026-04-28): Unit tests for payment email templates.
 *
 * Strategy:
 * - Templates are pure-function builders (no Spring context needed)
 * - Tests verify: subject contains business context, body contains key fields,
 *   owner alert contains client name + dashboard CTA, no WhatsApp references.
 *
 * Anti-pattern verified: grep "WhatsApp" = 0 hits in all LF-3 template output (CEO directiva Punto 2=A).
 */
@DisplayName("LF-3 — Email templates de pago")
class EmailNotificationLF3Test {

    private DepositPaymentSuccessEmailTemplate        depositSuccessTemplate;
    private RemainingPaymentSuccessEmailTemplate      remainingSuccessTemplate;
    private RemainingPaymentFailedClientEmailTemplate failedClientTemplate;
    private RemainingPaymentFailedOwnerEmailTemplate  failedOwnerTemplate;

    private Company company;
    private UserAccount owner;
    private Service svc;
    private Appointment appointment;

    @BeforeEach
    void setUp() {
        depositSuccessTemplate  = new DepositPaymentSuccessEmailTemplate();
        remainingSuccessTemplate = new RemainingPaymentSuccessEmailTemplate();
        failedClientTemplate    = new RemainingPaymentFailedClientEmailTemplate();
        failedOwnerTemplate     = new RemainingPaymentFailedOwnerEmailTemplate();

        owner = new UserAccount();
        owner.setEmail("laura@clinica.ar");
        owner.setFullName("Laura González");

        company = Company.builder()
                .id(1L)
                .name("Clínica Laura")
                .owner(owner)
                .build();

        svc = Service.builder()
                .id(5L)
                .name("Psicología")
                .company(company)
                .durationMinutes(50)
                .build();

        appointment = Appointment.builder()
                .id(200L)
                .date(LocalDate.of(2026, 5, 10))
                .startTime(LocalTime.of(15, 0))
                .company(company)
                .service(svc)
                .clientName("Juan Pérez")
                .build();
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Template: DepositPaymentSuccess
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("DepositPaymentSuccess — seña confirmada al cliente")
    class DepositPaymentSuccessTests {

        @Test
        @DisplayName("subject contiene nombre del negocio")
        void subject_containsBusinessName() {
            String subject = depositSuccessTemplate.buildSubject(appointment);
            assertThat(subject).contains("Clínica Laura");
        }

        @Test
        @DisplayName("body contiene monto de seña formateado")
        void body_containsDepositAmount() {
            String body = depositSuccessTemplate.buildBody(appointment,
                    new BigDecimal("5000"), null);
            assertThat(body).contains("5.000");
        }

        @Test
        @DisplayName("body contiene nombre del cliente")
        void body_containsClientName() {
            String body = depositSuccessTemplate.buildBody(appointment,
                    new BigDecimal("5000"), null);
            assertThat(body).contains("Juan Pérez");
        }

        @Test
        @DisplayName("body contiene fecha del turno")
        void body_containsDate() {
            String body = depositSuccessTemplate.buildBody(appointment,
                    new BigDecimal("5000"), null);
            assertThat(body).contains("10/05/2026");
        }

        @Test
        @DisplayName("body muestra saldo restante cuando remainingAmount > 0")
        void body_showsRemainingAmount_whenPositive() {
            String body = depositSuccessTemplate.buildBody(appointment,
                    new BigDecimal("5000"), new BigDecimal("10000"));
            assertThat(body).contains("10.000");
        }

        @Test
        @DisplayName("body no menciona saldo restante cuando remainingAmount es null")
        void body_omitsRemaining_whenNull() {
            String body = depositSuccessTemplate.buildBody(appointment,
                    new BigDecimal("15000"), null);
            assertThat(body).doesNotContain("Saldo restante");
        }

        @Test
        @DisplayName("NO contiene referencia a WhatsApp — CEO directiva V1.0 EMAIL ONLY")
        void body_doesNotContainWhatsApp() {
            String body = depositSuccessTemplate.buildBody(appointment,
                    new BigDecimal("5000"), new BigDecimal("10000"));
            assertThat(body).doesNotContainIgnoringCase("whatsapp");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Template: RemainingPaymentSuccess
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("RemainingPaymentSuccess — pago completo confirmado al cliente")
    class RemainingPaymentSuccessTests {

        @Test
        @DisplayName("subject contiene nombre del negocio")
        void subject_containsBusinessName() {
            String subject = remainingSuccessTemplate.buildSubject(appointment);
            assertThat(subject).contains("Clínica Laura");
        }

        @Test
        @DisplayName("body contiene monto pagado")
        void body_containsAmountPaid() {
            String body = remainingSuccessTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).contains("10.000");
        }

        @Test
        @DisplayName("body contiene nombre del cliente")
        void body_containsClientName() {
            String body = remainingSuccessTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).contains("Juan Pérez");
        }

        @Test
        @DisplayName("NO contiene referencia a WhatsApp")
        void body_doesNotContainWhatsApp() {
            String body = remainingSuccessTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).doesNotContainIgnoringCase("whatsapp");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Template: RemainingPaymentFailedClient
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("RemainingPaymentFailedClient — cobro fallido notificado al cliente")
    class RemainingPaymentFailedClientTests {

        @Test
        @DisplayName("subject contiene nombre del negocio")
        void subject_containsBusinessName() {
            String subject = failedClientTemplate.buildSubject(appointment);
            assertThat(subject).contains("Clínica Laura");
        }

        @Test
        @DisplayName("body contiene monto pendiente")
        void body_containsPendingAmount() {
            String body = failedClientTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).contains("10.000");
        }

        @Test
        @DisplayName("body contiene fecha del turno para contexto")
        void body_containsDate() {
            String body = failedClientTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).contains("10/05/2026");
        }

        @Test
        @DisplayName("body contiene instrucción de acción al cliente")
        void body_containsActionInstruction() {
            String body = failedClientTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).containsIgnoringCase("contactá");
        }

        @Test
        @DisplayName("NO contiene referencia a WhatsApp")
        void body_doesNotContainWhatsApp() {
            String body = failedClientTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).doesNotContainIgnoringCase("whatsapp");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Template: RemainingPaymentFailedOwner — OWNER ALERT (revenue en riesgo)
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("RemainingPaymentFailedOwner — owner alert cobro fallido")
    class RemainingPaymentFailedOwnerTests {

        @Test
        @DisplayName("subject contiene nombre del cliente — owner identifica al instante")
        void subject_containsClientName() {
            String subject = failedOwnerTemplate.buildSubject(appointment);
            assertThat(subject).contains("Juan Pérez");
        }

        @Test
        @DisplayName("body contiene monto no cobrado")
        void body_containsFailedAmount() {
            String body = failedOwnerTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).contains("10.000");
        }

        @Test
        @DisplayName("body contiene nombre del cliente para contexto del owner")
        void body_containsClientName() {
            String body = failedOwnerTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).contains("Juan Pérez");
        }

        @Test
        @DisplayName("body contiene CTA al dashboard del owner")
        void body_containsDashboardCta() {
            String body = failedOwnerTemplate.buildBody(appointment, new BigDecimal("10000"));
            // Owner must be able to act directly from the email
            assertThat(body).contains("vinda.app/owner/appointments");
        }

        @Test
        @DisplayName("body incluye saludo personalizado con nombre del owner")
        void body_containsOwnerFirstName() {
            String body = failedOwnerTemplate.buildBody(appointment, new BigDecimal("10000"));
            // Owner first name "Laura" extracted from "Laura González"
            assertThat(body).contains("Laura");
        }

        @Test
        @DisplayName("NO contiene referencia a WhatsApp — CEO directiva V1.0 EMAIL ONLY")
        void body_doesNotContainWhatsApp() {
            String body = failedOwnerTemplate.buildBody(appointment, new BigDecimal("10000"));
            assertThat(body).doesNotContainIgnoringCase("whatsapp");
        }

        @Test
        @DisplayName("body funciona con owner null — no NPE en edge case")
        void body_nullOwner_doesNotThrow() {
            Appointment noOwnerAppointment = Appointment.builder()
                    .id(999L)
                    .date(LocalDate.of(2026, 5, 10))
                    .startTime(LocalTime.of(15, 0))
                    .company(Company.builder().id(2L).name("Empresa Sin Owner").build())
                    .service(svc)
                    .clientName("Cliente X")
                    .build();

            // Must not throw NPE — owner may not be loaded in all contexts
            String body = failedOwnerTemplate.buildBody(noOwnerAppointment, new BigDecimal("5000"));
            assertThat(body).isNotNull().isNotBlank();
        }
    }
}
