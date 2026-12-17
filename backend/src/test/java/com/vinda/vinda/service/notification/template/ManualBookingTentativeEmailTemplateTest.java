package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CM1 Bug F1 (CEO 2026-05-23 voto A): tests para ManualBookingTentativeEmailTemplate
 * (template separado para reservas PENDING manual — NO dice "confirmado").
 * <p>
 * Verifica:
 * - Subject NO contiene "confirmado" (UX-LOCK fundamental del bug F1)
 * - Body usa Company.postBookingMessage del owner como copy principal
 * - WhatsApp del coordinador se renderiza como TEXTO, NO link clickeable (UX-LOCK Sub-D)
 * - Fallback de copy cuando postBookingMessage es null
 * - XSS escape en campos user-controlled (nombre de empresa, servicio, coordinador)
 */
@DisplayName("ManualBookingTentativeEmailTemplate — CM1 Bug F1 (CEO voto A)")
class ManualBookingTentativeEmailTemplateTest {

    private ManualBookingTentativeEmailTemplate template;

    @BeforeEach
    void setUp() {
        template = new ManualBookingTentativeEmailTemplate();
    }

    private Appointment buildAppointment(Company company, String serviceName) {
        Service service = Service.builder()
                .name(serviceName)
                .build();
        Appointment appointment = new Appointment();
        appointment.setCompany(company);
        appointment.setService(service);
        appointment.setClientName("Maria Gonzalez");
        appointment.setDate(LocalDate.of(2026, 6, 15));
        appointment.setStartTime(LocalTime.of(14, 30));
        return appointment;
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Subject — bug crítico F1: NO debe decir "confirmado"
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Subject — UX-LOCK NO 'confirmado'")
    class SubjectTests {

        @Test
        @DisplayName("subject contiene 'Recibimos tu reserva' + 'en proceso'")
        void subjectMatchesTentativeCopy() {
            Company company = Company.builder().name("Laura Psicóloga").build();
            Appointment appointment = buildAppointment(company, "Sesión 50 min");

            String subject = template.buildSubject(appointment);

            assertThat(subject).contains("Recibimos tu reserva");
            assertThat(subject).contains("en proceso");
        }

        @Test
        @DisplayName("subject NO contiene la palabra 'confirmado' (case-insensitive) — bug F1")
        void subjectNeverSaysConfirmed() {
            Company company = Company.builder().name("Laura Psicóloga").build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String subject = template.buildSubject(appointment);

            // Bug F1 core: paciente ansiosa NO debe leer "confirmado" cuando NO está confirmado
            assertThat(subject.toLowerCase()).doesNotContain("confirmado");
            assertThat(subject.toLowerCase()).doesNotContain("confirmada");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Body — copy del owner + WhatsApp como TEXTO (UX-LOCK Sub-D)
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Body — copy owner + datos coordinador")
    class BodyTests {

        @Test
        @DisplayName("body usa Company.postBookingMessage como copy principal (literal del owner)")
        void bodyUsesOwnerPostBookingMessage() {
            String ownerSpeech = "Andy se va a contactar por WhatsApp en las próximas 24 horas hábiles. "
                    + "Tené a mano tu DNI y obra social.";
            Company company = Company.builder()
                    .name("Clínica Laura")
                    .postBookingMessage(ownerSpeech)
                    .coordinatorName("Andy")
                    .build();
            Appointment appointment = buildAppointment(company, "Primera consulta");

            String body = template.buildBody(appointment);

            assertThat(body).contains(ownerSpeech);
        }

        @Test
        @DisplayName("body usa fallback genérico cuando postBookingMessage es null")
        void bodyFallbacksWhenPostBookingMessageNull() {
            Company company = Company.builder()
                    .name("Clínica Laura")
                    .postBookingMessage(null)
                    .build();
            Appointment appointment = buildAppointment(company, "Consulta");

            String body = template.buildBody(appointment);

            // Fallback NO dice "confirmado" — solo "Recibimos tu solicitud"
            assertThat(body).contains("Recibimos tu solicitud de reserva");
            assertThat(body.toLowerCase()).doesNotContain("turno confirmado");
        }

        @Test
        @DisplayName("body usa fallback cuando postBookingMessage está blank (whitespace only)")
        void bodyFallbacksWhenPostBookingMessageBlank() {
            Company company = Company.builder()
                    .name("Clínica Laura")
                    .postBookingMessage("   ")
                    .build();
            Appointment appointment = buildAppointment(company, "Consulta");

            String body = template.buildBody(appointment);

            assertThat(body).contains("Recibimos tu solicitud de reserva");
        }

        @Test
        @DisplayName("body NUNCA contiene 'Turno confirmado' (bug F1 core)")
        void bodyNeverSaysTurnoConfirmado() {
            Company company = Company.builder()
                    .name("Laura Psicóloga")
                    .postBookingMessage("Te confirmamos pronto.")
                    .build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String body = template.buildBody(appointment);

            // Bug F1: el cliente NUNCA debe leer "Turno confirmado" en este flow.
            assertThat(body).doesNotContain("Turno confirmado");
            assertThat(body).doesNotContain("turno confirmado");
            assertThat(body).doesNotContain("tu turno está confirmado");
        }

        @Test
        @DisplayName("body greeting NO confirma — usa 'Recibimos tu reserva'")
        void bodyGreetingTentative() {
            Company company = Company.builder().name("Laura").build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String body = template.buildBody(appointment);

            assertThat(body).contains("Recibimos tu reserva");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Coordinador — WhatsApp como TEXTO (UX-LOCK Sub-D), no link clickeable
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Coordinador — WhatsApp como TEXTO (UX-LOCK Sub-D)")
    class CoordinatorTests {

        @Test
        @DisplayName("body contiene nombre del coordinador y WhatsApp como texto cuando ambos están configurados")
        void bodyContainsCoordinatorNameAndWhatsappAsText() {
            Company company = Company.builder()
                    .name("Clínica Laura")
                    .coordinatorName("Andy")
                    .coordinatorWhatsapp("+5491155555555")
                    .build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String body = template.buildBody(appointment);

            assertThat(body).contains("Andy");
            assertThat(body).contains("+5491155555555");
        }

        @Test
        @DisplayName("UX-LOCK Sub-D: WhatsApp NO se renderiza como href wa.me link clickeable")
        void whatsappNeverRenderedAsClickableLink() {
            Company company = Company.builder()
                    .name("Clínica Laura")
                    .coordinatorName("Andy")
                    .coordinatorWhatsapp("+5491155555555")
                    .build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String body = template.buildBody(appointment);

            // UX-LOCK Sub-D: NO wa.me, NO href con el número, NO ctaButton wrapping del WA.
            // El número se ve como texto plano dentro del detailRow.
            assertThat(body).doesNotContain("wa.me/");
            assertThat(body).doesNotContain("href=\"https://wa.me");
            assertThat(body).doesNotContain("href='https://wa.me");
            assertThat(body).doesNotContain("tel:+5491155555555"); // tampoco como tel: link
        }

        @Test
        @DisplayName("body omite sección coordinador cuando coordinatorName es null")
        void bodyOmitsCoordinatorSectionWhenNoName() {
            Company company = Company.builder()
                    .name("Clínica Laura")
                    .coordinatorName(null)
                    .build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String body = template.buildBody(appointment);

            // No debe aparecer el heading "¿Quién te va a contactar?" si no hay coordinador definido
            assertThat(body).doesNotContain("¿Quién te va a contactar?");
        }

        @Test
        @DisplayName("body muestra coordinador pero omite WhatsApp cuando whatsapp es null")
        void bodyShowsCoordinatorButOmitsWhatsappWhenNull() {
            Company company = Company.builder()
                    .name("Clínica Laura")
                    .coordinatorName("Andy")
                    .coordinatorWhatsapp(null)
                    .build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String body = template.buildBody(appointment);

            assertThat(body).contains("Andy");
            assertThat(body).contains("¿Quién te va a contactar?");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  XSS escape — patrón replicado de EmailNotificationManualBookingTest
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("XSS escape — companyName / serviceName / coordinatorName / postBookingMessage")
    class XssEscapingTests {

        @Test
        @DisplayName("companyName con <script> payload → escape produce &lt;script&gt;")
        void companyNameXssEscaped() {
            Company company = Company.builder()
                    .name("<script>alert(1)</script>")
                    .coordinatorName("Andy")
                    .build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String body = template.buildBody(appointment);

            assertThat(body).doesNotContain("<script>alert(1)</script>");
            assertThat(body).contains("&lt;script&gt;alert(1)&lt;/script&gt;");
        }

        @Test
        @DisplayName("serviceName con <img onerror> payload → escape lo neutraliza")
        void serviceNameXssEscaped() {
            Company company = Company.builder().name("Clínica Laura").build();
            Appointment appointment = buildAppointment(company, "<img src=x onerror=alert(1)>");

            String body = template.buildBody(appointment);

            assertThat(body).doesNotContain("<img src=x onerror=alert(1)>");
            assertThat(body).contains("&lt;img src=x onerror=alert(1)&gt;");
        }

        @Test
        @DisplayName("coordinatorName con HTML payload → escape lo neutraliza")
        void coordinatorNameXssEscaped() {
            Company company = Company.builder()
                    .name("Clínica Laura")
                    .coordinatorName("<a href=javascript:alert(1)>Andy</a>")
                    .coordinatorWhatsapp("+549111")
                    .build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String body = template.buildBody(appointment);

            assertThat(body).doesNotContain("<a href=javascript:alert(1)>Andy</a>");
            assertThat(body).contains("&lt;a href=javascript:alert(1)&gt;Andy&lt;/a&gt;");
        }

        @Test
        @DisplayName("postBookingMessage con <script> → escape lo neutraliza (owner editable, untrusted)")
        void postBookingMessageXssEscaped() {
            // El owner edita postBookingMessage libremente — un owner malicioso (o comprometido)
            // podría inyectar HTML. BaseEmailLayout.paragraph escapa antes de interpolar.
            Company company = Company.builder()
                    .name("Clínica Laura")
                    .postBookingMessage("<script>fetch('//evil')</script>")
                    .build();
            Appointment appointment = buildAppointment(company, "Sesión");

            String body = template.buildBody(appointment);

            assertThat(body).doesNotContain("<script>fetch('//evil')</script>");
            assertThat(body).contains("&lt;script&gt;fetch");
        }

        @Test
        @DisplayName("texto normal sin payload → body legible para el cliente")
        void normalTextStillReadable() {
            Company company = Company.builder()
                    .name("Clínica Laura González")
                    .coordinatorName("Andy Pérez")
                    .coordinatorWhatsapp("+5491155555555")
                    .postBookingMessage("Te contactamos en 24h con Tom & Jerry.")
                    .build();
            Appointment appointment = buildAppointment(company, "Sesión psicología 50 min");

            String body = template.buildBody(appointment);

            assertThat(body).contains("Andy Pérez");
            assertThat(body).contains("+5491155555555");
            assertThat(body).contains("Sesión psicología 50 min");
            // Ampersand escapado por BaseEmailLayout.escapeHtml
            assertThat(body).contains("Tom &amp; Jerry");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Timezone — sufijo en hora cuando branch tiene timezone explícito
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Timezone suffix")
    class TimezoneTests {

        @Test
        @DisplayName("hora muestra sufijo 'hora Argentina' cuando branch es timezone AR")
        void argentinaTimezoneShowsArgentinaSuffix() {
            Branch branch = Branch.builder()
                    .timezone("America/Argentina/Buenos_Aires")
                    .build();
            Company company = Company.builder().name("Laura").build();
            Appointment appointment = buildAppointment(company, "Sesión");
            appointment.setBranch(branch);

            String body = template.buildBody(appointment);

            assertThat(body).contains("hora Argentina");
        }

        @Test
        @DisplayName("sin branch → no agrega sufijo de timezone")
        void noBranchNoTimezoneSuffix() {
            Company company = Company.builder().name("Laura").build();
            Appointment appointment = buildAppointment(company, "Sesión");
            // No branch

            String body = template.buildBody(appointment);

            assertThat(body).doesNotContain("hora Argentina");
        }
    }
}
