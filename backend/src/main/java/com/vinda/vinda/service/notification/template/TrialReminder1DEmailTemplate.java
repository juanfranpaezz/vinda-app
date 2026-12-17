package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template for trial last-day reminder (day 30 of 30-day trial).
 *
 * Trigger: TrialReminderScheduler at 8 AM Buenos Aires time when daysUntilExpiry == 1.
 * Recipient: company owner (billing@vinda.app sender).
 * Tone: high urgency — tomorrow the account suspends if no payment is configured.
 *
 * Extracted from EmailNotificationServiceImpl#buildTrialReminderLastDayHtml (inline before 2026-04-21).
 * Extraction rationale: consistent with other template classes, simplifies impl, enables testing.
 */
@Component
public class TrialReminder1DEmailTemplate {

    public String buildSubject() {
        return "Hoy es tu último día de prueba en VINDA";
    }

    /**
     * Builds the last-day reminder email body.
     *
     * @param ownerFirstName first name of the company owner (null-safe)
     * @param companyName    name of the company on trial
     * @return complete HTML string using BaseEmailLayout
     */
    public String buildBody(String ownerFirstName, String companyName) {
        // billingUrl: payment must be configured TODAY or account suspends at midnight (TrialExpiryScheduler 2AM)
        String billingUrl = "https://vinda.app/owner/billing";

        String greeting = (ownerFirstName != null && !ownerFirstName.isBlank())
                ? "Hola, " + ownerFirstName + "!"
                : "Hola!";

        String safeCompanyName = BaseEmailLayout.escapeHtml(
                companyName != null && !companyName.isBlank() ? companyName : "tu negocio");

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading(greeting));

        body.append(BaseEmailLayout.paragraph(
                "Hoy es tu último día de prueba gratuita en VINDA."));

        body.append(BaseEmailLayout.paragraph(
                "Mañana tu cuenta se suspende si no configurás un método de pago. "
                + "No pierdas acceso a tu agenda de " + safeCompanyName + "."));

        body.append(BaseEmailLayout.ctaButton("Configurar pago ahora", billingUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Si tenés alguna pregunta, respondé este email y te ayudamos."));

        return BaseEmailLayout.wrap(
                "Hoy es tu último día de prueba — VINDA",
                body.toString());
    }
}
