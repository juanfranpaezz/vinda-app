package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template for trial reminder at T-7 days (23 days into 30-day trial).
 *
 * Trigger: TrialReminderScheduler at 8 AM Buenos Aires time when daysUntilExpiry == 7.
 * Recipient: company owner (billing@vinda.app sender).
 * Tone: informational / soft nudge — owner still has a week, no urgency pressure.
 */
@Component
public class TrialReminder7DEmailTemplate {

    public String buildSubject() {
        return "Tu prueba gratuita termina en 7 días — VINDA";
    }

    /**
     * Builds the 7-day reminder email body.
     *
     * @param ownerFirstName first name of the company owner (null-safe, falls back to "Hola!")
     * @param companyName    name of the company on trial
     * @return complete HTML string using BaseEmailLayout
     */
    public String buildBody(String ownerFirstName, String companyName) {
        // billingUrl: owner billing page where they configure payment method (Pricing V3 2026-04-19)
        String billingUrl = "https://vinda.app/owner/billing";

        String greeting = (ownerFirstName != null && !ownerFirstName.isBlank())
                ? "Hola, " + ownerFirstName + "!"
                : "Hola!";

        String safeCompanyName = BaseEmailLayout.escapeHtml(
                companyName != null && !companyName.isBlank() ? companyName : "tu negocio");

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading(greeting));

        body.append(BaseEmailLayout.paragraph(
                "Tu prueba gratuita de VINDA termina en 7 días."));

        body.append(BaseEmailLayout.paragraph(
                "Aprovechá esta semana para explorar todas las funciones y "
                + "decidir el plan que mejor se adapta a " + safeCompanyName + "."));

        // Info box: plan pricing context so owner can decide without leaving the email
        StringBuilder infoContent = new StringBuilder();
        infoContent.append(BaseEmailLayout.detailRow("Plan Básico", "$29.900/mes"));
        infoContent.append(BaseEmailLayout.detailRow("Plan Profesional", "$59.900/mes"));
        infoContent.append(BaseEmailLayout.detailRow("Plan Empresa", "$99.900/mes"));
        body.append(BaseEmailLayout.infoBox(infoContent.toString()));

        body.append(BaseEmailLayout.ctaButton("Ver planes y precios", billingUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Si tenés alguna pregunta sobre los planes, respondé este email y te ayudamos."));

        return BaseEmailLayout.wrap(
                "Quedan 7 días de prueba en VINDA — elegí tu plan",
                body.toString());
    }
}
