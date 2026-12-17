package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template for trial reminder at T-3 days (day 28 of 30-day trial).
 *
 * Trigger: TrialReminderScheduler at 8 AM Buenos Aires time when daysUntilExpiry == 3.
 * Recipient: company owner (billing@vinda.app sender).
 * Tone: moderate urgency — 3 days is still actionable but the window is closing.
 *
 * Extracted from EmailNotificationServiceImpl#buildTrialReminder3DaysHtml (inline before 2026-04-21).
 * Extraction rationale: consistent with other template classes, simplifies impl, enables testing.
 */
@Component
public class TrialReminder3DEmailTemplate {

    public String buildSubject() {
        return "Te quedan 3 días de prueba en VINDA";
    }

    /**
     * Builds the 3-day reminder email body.
     *
     * @param ownerFirstName first name of the company owner (null-safe)
     * @param companyName    name of the company on trial
     * @return complete HTML string using BaseEmailLayout
     */
    public String buildBody(String ownerFirstName, String companyName) {
        // billingUrl: owner must configure payment here to avoid suspension on day 31
        String billingUrl = "https://vinda.app/owner/billing";

        String greeting = (ownerFirstName != null && !ownerFirstName.isBlank())
                ? "Hola, " + ownerFirstName + "!"
                : "Hola!";

        String safeCompanyName = BaseEmailLayout.escapeHtml(
                companyName != null && !companyName.isBlank() ? companyName : "tu negocio");

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading(greeting));

        body.append(BaseEmailLayout.paragraph(
                "Tu prueba gratuita de VINDA termina en 3 días."));

        body.append(BaseEmailLayout.paragraph(
                "Para seguir usando " + safeCompanyName
                + " sin interrupciones, configurá tu método de pago ahora."));

        body.append(BaseEmailLayout.ctaButton("Configurar pago ahora", billingUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Si tenés alguna pregunta, respondé este email y te ayudamos."));

        return BaseEmailLayout.wrap(
                "Te quedan 3 días de prueba en VINDA — configurá tu pago",
                body.toString());
    }
}
