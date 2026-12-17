package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.service.notification.template.AppointmentCreatedEmailTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for AppointmentCreatedEmailTemplate.
 *
 * Critical test (CRIT-02, R-phase 2026-04-24): verifies that the meeting link in the
 * email is a real clickable <a href="..."> tag and NOT escaped literal text.
 * The root cause was BaseEmailLayout.paragraph() calling escapeHtml() on the entire input.
 * Fix: plain paragraph() for text + ctaButton() for the link.
 */
@DisplayName("AppointmentCreatedEmailTemplate")
class AppointmentCreatedEmailTemplateTest {

    private AppointmentCreatedEmailTemplate template;
    private Company company;
    private Service svc;
    private Appointment baseAppointment;

    @BeforeEach
    void setUp() {
        template = new AppointmentCreatedEmailTemplate();

        company = Company.builder()
                .id(1L)
                .name("Clínica Test")
                .build();

        svc = Service.builder()
                .id(5L)
                .name("Consulta Online")
                .company(company)
                .durationMinutes(60)
                .build();

        baseAppointment = Appointment.builder()
                .id(100L)
                .date(LocalDate.of(2026, 5, 1))
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(11, 0))
                .status(AppointmentStatus.CONFIRMED)
                .modality(AppointmentModality.VIRTUAL)
                .company(company)
                .service(svc)
                .clientName("Ana López")
                .build();
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  CRIT-02: meeting link rendered as real href, not escaped text
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Virtual appointment — meeting link rendering (CRIT-02)")
    class MeetingLinkRenderingTests {

        @Test
        @DisplayName("streamingUrl presente → body contiene <a href=...> clickable (CRIT-02)")
        void buildBody_withStreamingUrl_containsRealHrefTag() {
            // CRIT-02 fix verification: before the fix, paragraph() called escapeHtml() on
            // the full input, converting <a href="..."> to &lt;a href=&quot;...&gt; visible text.
            // After fix: ctaButton() is used for the link — it does NOT escape the URL.
            baseAppointment.setStreamingUrl("https://zoom.us/j/123456789");

            String body = template.buildBody(baseAppointment);

            // Must contain a real href attribute pointing to the meeting URL
            assertThat(body)
                    .as("Email body must contain a real clickable link (not escaped text)")
                    .contains("href=\"https://zoom.us/j/123456789\"");
        }

        @Test
        @DisplayName("streamingUrl presente → body NO contiene href HTML escapado como &lt;a (CRIT-02)")
        void buildBody_withStreamingUrl_doesNotContainEscapedTag() {
            // This is the pre-fix behavior that CRIT-02 removes.
            // If this test fails, the escaping regression was re-introduced.
            baseAppointment.setStreamingUrl("https://zoom.us/j/123456789");

            String body = template.buildBody(baseAppointment);

            assertThat(body)
                    .as("Email body must NOT contain escaped HTML anchor tag as literal text")
                    .doesNotContain("&lt;a href");
        }

        @Test
        @DisplayName("streamingUrl null → body contiene mensaje genérico sin link")
        void buildBody_withNullStreamingUrl_containsGenericMessage() {
            // When no URL is configured, a generic message should appear instead.
            // This is the fallback path — not affected by CRIT-02.
            baseAppointment.setStreamingUrl(null);

            String body = template.buildBody(baseAppointment);

            assertThat(body)
                    .as("Email body must contain generic virtual message when no URL is set")
                    .contains("Tu profesional te compartirá el enlace");
        }

        @Test
        @DisplayName("Turno IN_PERSON → body NO contiene ningún link de reunión virtual")
        void buildBody_inPerson_doesNotContainMeetingLink() {
            baseAppointment.setModality(AppointmentModality.IN_PERSON);
            baseAppointment.setStreamingUrl("https://zoom.us/j/shouldNotAppear");

            String body = template.buildBody(baseAppointment);

            // Email template gates on modality == VIRTUAL; IN_PERSON emails must not
            // show the meeting link even if streamingUrl is present on the appointment.
            assertThat(body)
                    .as("IN_PERSON email must not contain virtual meeting link")
                    .doesNotContain("Unirse a la sesión virtual");
        }
    }
}
