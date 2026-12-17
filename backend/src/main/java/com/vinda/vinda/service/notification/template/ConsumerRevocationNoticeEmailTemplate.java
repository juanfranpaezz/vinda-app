package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template confirming a consumer's own consent revocation.
 *
 * Trigger: ConsumerLinkServiceImpl.revokeLink() — consumer-initiated revocation.
 * Recipient: the consumer who revoked consent.
 *
 * LEGAL MANDATORY — Ley 25.326 Art. 16 (Argentina):
 *   The data controller (VINDA) must confirm in writing when a data subject
 *   exercises their right of revocation (derecho de rectificación/cancelación).
 *   Failure to send this notice within 5 business days constitutes a violation
 *   subject to AAIP sanctions. This email satisfies that obligation.
 */
@Component
public class ConsumerRevocationNoticeEmailTemplate {

    public String buildSubject() {
        return "Confirmación de revocación de consentimiento";
    }

    /**
     * Builds the revocation notice email body.
     *
     * @param consumerName     full name of the consumer who revoked consent
     * @param businessName     name of the business from which consent was revoked
     * @param auditTrailNumber optional audit trail reference (may be null for V1)
     * @return complete HTML string using BaseEmailLayout
     */
    public String buildBody(String consumerName, String businessName, String auditTrailNumber) {
        String displayConsumer = (consumerName != null && !consumerName.isBlank()) ? consumerName : "Usuario";
        String displayBusiness = (businessName != null && !businessName.isBlank()) ? businessName : "el negocio";
        String firstName = displayConsumer.contains(" ")
                ? displayConsumer.substring(0, displayConsumer.indexOf(' '))
                : displayConsumer;
        String privacyUrl = "https://vinda.app/privacidad";

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("Revocación de consentimiento confirmada."));

        // BP-04 2026-04-20: Do NOT pre-escape displayBusiness — paragraph() escapes internally.
        body.append(BaseEmailLayout.paragraph(
                "Hola, " + firstName + ". Confirmamos que recibimos tu solicitud de revocación "
                + "de consentimiento con " + displayBusiness + " y fue procesada exitosamente."));

        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Negocio", displayBusiness));
        details.append(BaseEmailLayout.detailRow("Acción", "Revocación de consentimiento"));
        // Ley 25.326 Art. 16: audit trail number provides legal traceability
        if (auditTrailNumber != null && !auditTrailNumber.isBlank()) {
            details.append(BaseEmailLayout.detailRow("N° de referencia", auditTrailNumber));
        }
        body.append(BaseEmailLayout.infoBox(details.toString()));

        // Ley 25.326 Art. 16 — explicit statement of what was done (legal obligation)
        // BP-04 2026-04-20: Do NOT pre-escape displayBusiness — paragraph() escapes internally.
        body.append(BaseEmailLayout.paragraph(
                "Como consecuencia de esta revocación: "
                + displayBusiness + " ya no tiene acceso a tu historial en VINDA. "
                + "Tus datos personales están protegidos conforme a la Ley 25.326 de Protección de Datos Personales."));

        body.append(BaseEmailLayout.paragraph(
                "Si considerás que tus datos personales fueron utilizados de forma indebida, "
                + "podés presentar una denuncia ante la AAIP (Agencia de Acceso a la Información Pública)."));

        body.append(BaseEmailLayout.secondaryButton("Política de privacidad", privacyUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Conservá este email como comprobante de tu revocación."));

        return BaseEmailLayout.wrap(
                "Confirmación de revocación de consentimiento — VINDA",
                body.toString());
    }
}
