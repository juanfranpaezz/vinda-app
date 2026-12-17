package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template confirming a consumer's first-time link to a business.
 *
 * Trigger: ConsentRecordServiceImpl.createConsentRecord() when action == GRANT
 *          and this is the consumer's first consent with this business.
 * Recipient: the consumer who established the link.
 */
@Component
public class ConsumerLinkConfirmationEmailTemplate {

    /**
     * @param businessName name of the business the consumer linked to
     */
    public String buildSubject(String businessName) {
        String safeName = (businessName != null && !businessName.isBlank()) ? businessName : "un negocio";
        return "Vinculación confirmada con " + safeName;
    }

    /**
     * Builds the link confirmation email body.
     *
     * @param consumerName full name of the consumer
     * @param businessName name of the business linked
     * @return complete HTML string using BaseEmailLayout
     */
    public String buildBody(String consumerName, String businessName) {
        String displayConsumer = (consumerName != null && !consumerName.isBlank()) ? consumerName : "Usuario";
        String displayBusiness = (businessName != null && !businessName.isBlank()) ? businessName : "el negocio";
        String firstName = displayConsumer.contains(" ")
                ? displayConsumer.substring(0, displayConsumer.indexOf(' '))
                : displayConsumer;
        String linksUrl = "https://vinda.app/consumer/links";
        String privacyUrl = "https://vinda.app/privacidad";

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading(
                "¡Hola, " + firstName + "! Tu vinculación está confirmada."));

        // BP-04 2026-04-20: Do NOT pre-escape displayBusiness — paragraph() escapes internally.
        body.append(BaseEmailLayout.paragraph(
                "Ya estás vinculado/a con " + displayBusiness + " en VINDA. "
                + "A continuación encontrás un resumen de lo que esto implica."));

        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Negocio", displayBusiness));
        details.append(BaseEmailLayout.detailRow("Acceso habilitado", "Historial de turnos"));
        details.append(BaseEmailLayout.detailRow("Estado", "Activo"));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        // BP-04 2026-04-20: Do NOT pre-escape displayBusiness — paragraph() escapes internally.
        body.append(BaseEmailLayout.paragraph(
                "Con esta vinculación, " + displayBusiness
                + " puede ver tu historial de turnos dentro de VINDA. "
                + "Podés ver, modificar o revocar los permisos en cualquier momento desde tu perfil."));

        body.append(BaseEmailLayout.ctaButton("Ver mis vinculaciones", linksUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Para más información sobre cómo protegemos tus datos, consultá nuestra política de privacidad."));

        body.append(BaseEmailLayout.secondaryButton("Política de privacidad", privacyUrl));

        return BaseEmailLayout.wrap(
                "Vinculación confirmada con " + displayBusiness + " — VINDA",
                body.toString());
    }
}
