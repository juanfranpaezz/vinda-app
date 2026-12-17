package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template notifying a consumer that a business revoked their access.
 *
 * Trigger: ConsumerLinkServiceImpl when a business-initiated block/revoke occurs.
 * Recipient: the consumer whose link was revoked by the business.
 *
 * Ley 25.326 (Argentina Data Protection): consumer must be notified of any
 * change to their data access rights. This notification fulfills that obligation.
 */
@Component
public class ConsumerPermissionRevokedEmailTemplate {

    /**
     * @param businessName name of the business that revoked access
     */
    public String buildSubject(String businessName) {
        String safeName = (businessName != null && !businessName.isBlank()) ? businessName : "Un negocio";
        return safeName + " revocó tu acceso";
    }

    /**
     * Builds the permission-revoked email body.
     *
     * @param consumerName full name of the consumer
     * @param businessName name of the business that revoked access
     * @return complete HTML string using BaseEmailLayout
     */
    public String buildBody(String consumerName, String businessName) {
        String displayConsumer = (consumerName != null && !consumerName.isBlank()) ? consumerName : "Usuario";
        String displayBusiness = (businessName != null && !businessName.isBlank()) ? businessName : "el negocio";
        String firstName = displayConsumer.contains(" ")
                ? displayConsumer.substring(0, displayConsumer.indexOf(' '))
                : displayConsumer;
        String privacyUrl = "https://vinda.app/privacidad";
        String contactUrl = "mailto:privacidad@vinda.app";

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("Hola, " + firstName + ". Cambio en tu acceso."));

        // BP-04 2026-04-20: Do NOT pre-escape displayBusiness here — paragraph() calls
        // escapeHtml() internally. Pre-escaping causes double-escape: & → &amp;amp;
        body.append(BaseEmailLayout.paragraph(
                displayBusiness
                + " revocó el acceso que tenías en VINDA. "
                + "A partir de ahora, este negocio ya no puede ver ni gestionar tu información."));

        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Negocio", displayBusiness));
        details.append(BaseEmailLayout.detailRow("Estado del acceso", "Revocado"));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        // Ley 25.326 Art. 6 — consumer must be informed of data handling changes
        body.append(BaseEmailLayout.paragraph(
                "Tus datos están protegidos por la Ley 25.326 de Protección de Datos Personales de Argentina. "
                + "Si querés solicitar la eliminación de tu información, contactanos."));

        body.append(BaseEmailLayout.secondaryButton("Más información sobre privacidad", privacyUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Para solicitar la eliminación de tus datos, escribí a privacidad@vinda.app."));

        return BaseEmailLayout.wrap(
                displayBusiness + " revocó tu acceso en VINDA",
                body.toString());
    }
}
