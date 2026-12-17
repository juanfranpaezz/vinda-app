package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template for consumer welcome after successful OTP verification.
 *
 * Trigger: ConsumerAuthServiceImpl.verifyOtp() on first successful OTP verification.
 * Recipient: newly verified consumer.
 */
@Component
public class ConsumerWelcomeEmailTemplate {

    public String buildSubject() {
        return "¡Bienvenido/a a VINDA!";
    }

    /**
     * Builds the welcome email body.
     *
     * @param consumerName full name of the newly registered consumer
     * @return complete HTML string using BaseEmailLayout
     */
    public String buildBody(String consumerName) {
        String appUrl = "https://vinda.app";
        String displayName = (consumerName != null && !consumerName.isBlank())
                ? consumerName.trim()
                : "nuevo usuario";

        // Use first name only for greeting warmth
        String firstName = displayName.contains(" ")
                ? displayName.substring(0, displayName.indexOf(' '))
                : displayName;

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("¡Hola, " + firstName + "! Ya sos parte de VINDA."));

        body.append(BaseEmailLayout.paragraph(
                "Tu cuenta fue verificada con éxito. "
                + "Ya podés vincularte con negocios para gestionar tus turnos en un solo lugar."));

        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Tu cuenta", displayName));
        details.append(BaseEmailLayout.detailRow("Estado", "Verificada"));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        body.append(BaseEmailLayout.paragraph(
                "Con VINDA podés ver tu historial de turnos, recibir recordatorios y gestionar "
                + "tus reservas desde cualquier dispositivo."));

        body.append(BaseEmailLayout.ctaButton("Ir a VINDA", appUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Si no fuiste vos quien creó esta cuenta, respondé este email de inmediato."));

        return BaseEmailLayout.wrap(
                "Tu cuenta VINDA fue verificada — ya podés empezar",
                body.toString());
    }
}
