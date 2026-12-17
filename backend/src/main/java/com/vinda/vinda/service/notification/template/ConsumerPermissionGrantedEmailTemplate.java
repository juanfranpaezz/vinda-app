package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template notifying a consumer that a business granted them access.
 *
 * Trigger: ConsentRecordServiceImpl.createConsentRecord() when action == GRANT.
 * Recipient: the consumer whose link was granted.
 */
@Component
public class ConsumerPermissionGrantedEmailTemplate {

    /**
     * @param businessName name of the business that granted access
     */
    public String buildSubject(String businessName) {
        String safeName = (businessName != null && !businessName.isBlank()) ? businessName : "Un negocio";
        return safeName + " te otorgó acceso";
    }

    /**
     * Builds the permission-granted email body.
     *
     * @param consumerName full name of the consumer
     * @param businessName name of the business that granted access
     * @return complete HTML string using BaseEmailLayout
     */
    public String buildBody(String consumerName, String businessName) {
        String displayConsumer = (consumerName != null && !consumerName.isBlank()) ? consumerName : "Usuario";
        String displayBusiness = (businessName != null && !businessName.isBlank()) ? businessName : "el negocio";
        String firstName = displayConsumer.contains(" ")
                ? displayConsumer.substring(0, displayConsumer.indexOf(' '))
                : displayConsumer;
        String appUrl = "https://vinda.app/consumer/links";

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("¡Hola, " + firstName + "! Tenés acceso nuevo."));

        // BP-04 2026-04-20: Do NOT pre-escape displayBusiness here — paragraph() calls
        // escapeHtml() internally. Pre-escaping causes double-escape: & → &amp;amp;
        body.append(BaseEmailLayout.paragraph(
                displayBusiness
                + " te otorgó acceso a tu historial en VINDA. "
                + "Ahora podés ver y gestionar tu actividad con este negocio desde tu cuenta."));

        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Negocio", displayBusiness));
        details.append(BaseEmailLayout.detailRow("Acceso otorgado", "Historial de turnos"));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        body.append(BaseEmailLayout.paragraph(
                "Podés revisar qué permisos tenés habilitados desde tu perfil en VINDA "
                + "y revocarlos en cualquier momento si así lo decidís."));

        body.append(BaseEmailLayout.ctaButton("Ver mis vinculaciones", appUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Si no reconocés este negocio, podés revocar el acceso directamente desde tu cuenta."));

        return BaseEmailLayout.wrap(
                displayBusiness + " te otorgó acceso en VINDA",
                body.toString());
    }
}
