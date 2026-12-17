package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template for professional/supervisor invitations sent to recipients
 * who do NOT yet have a VINDA account (Caso B invitation flow).
 *
 * Trigger: ProfessionalInvitationServiceImpl.inviteProfessional() when the invitee
 *          email is not found in user_accounts.
 * Recipient: any email address (no VINDA account required).
 *
 * The CTA directs the recipient to /register on vinda.app so they can create an
 * account. After successful registration, the system automatically detects pending
 * invitations by email and shows an in-app notification to accept or reject.
 *
 * Copy is bilingual-neutral Spanish (Argentina).
 */
@Component
public class ProfessionalInvitationEmailTemplate {

    // ?returnUrl=%2Finvitations: after registration + email verification + login, the user is
    // redirected to /invitations automatically so they can accept or reject the pending invitation.
    // Without this param the user lands on the generic dashboard with no visible CTA to the
    // invitation — root cause of the "link no funciona" regression (CEO 2026-05-15).
    private static final String REGISTER_URL = "https://vinda.app/register?returnUrl=%2Finvitations";
    // 2026-05-16: URL con token cripto-seguro para flow "register-with-invitation" — el frontend
    // pre-llena+lockea email + skip verify (posesión email demostrada al abrir el link).
    // Placeholder {TOKEN} es reemplazado en runtime con el UUID generado por
    // ProfessionalInvitationServiceImpl. Hardcodeado el host vinda.app porque los emails de
    // producción no deben apuntar a localhost ni a entornos staging.
    // Frente 9 (token leak via referrer): /register monta Referrer-Policy: no-referrer-when-downgrade
    // por default; el token NO se filtra a terceros cuando navega a otros dominios.
    private static final String REGISTER_WITH_TOKEN_URL =
            "https://vinda.app/register?invitationToken=%s&returnUrl=%%2Finvitations";
    private static final String APP_URL = "https://vinda.app";

    public String buildSubject(String companyName) {
        if (companyName != null && !companyName.isBlank()) {
            // Subject is plain text — no HTML encoding needed (MimeMessageHelper handles charset)
            return companyName.trim() + " te invitó a unirte a su equipo en VINDA";
        }
        return "Tenés una invitación para unirte a un equipo en VINDA";
    }

    /**
     * Builds the invitation email body for a recipient without a VINDA account.
     *
     * @param companyName   name of the company sending the invitation
     * @param inviterEmail  email of the owner/supervisor who sent the invitation (displayed as sender info)
     * @param role          target role: "PROFESSIONAL" or "SUPERVISOR" (used for copy)
     * @param expiryDays    days until the invitation expires (used in the email body)
     * @param customMessage optional personalised message from the inviter; null/blank means no message box
     * @param uniqueToken   UUID v4 cripto-seguro que firma la posesión del email — si presente,
     *                      el CTA lleva ?invitationToken=X y el frontend pre-llena+lockea email +
     *                      skip verify. Null tolerado: el CTA cae al flow normal (verify por código).
     * @return complete HTML string using BaseEmailLayout
     */
    public String buildBody(String companyName, String inviterEmail, String role,
                            long expiryDays, String customMessage, String uniqueToken) {

        String safeCompany = (companyName != null && !companyName.isBlank())
                ? companyName.trim()
                : "una empresa";

        // Human-readable role label.
        // Multi-rol: "role" puede llegar como label pre-construido desde buildRolesLabel()
        // (ej: "profesional y supervisor") o como enum name legacy ("PROFESSIONAL", "SUPERVISOR").
        // Si es un enum name en mayúsculas → traducir. Si ya es label legible → usar directo.
        String roleLabel;
        if ("SUPERVISOR".equalsIgnoreCase(role)) {
            roleLabel = "supervisora/supervisor";
        } else if ("PROFESSIONAL".equalsIgnoreCase(role)) {
            roleLabel = "profesional";
        } else {
            // Ya es un label legible generado por buildRolesLabel() (ej: "profesional y supervisor")
            roleLabel = role != null ? role : "profesional";
        }

        // CTA link selection:
        // - Si uniqueToken NO es null/blank → URL con ?invitationToken=X (flow nuevo: pre-llena
        //   email bloqueado + skip verify-email).
        // - Si es null/blank → URL legacy sin token (retrocompat con invitaciones pre-rollout 2026-05-16).
        // Frente 9 (leak): el token solo aparece en el href; nunca en texto plano del cuerpo
        // (evita screenshot/forward del email leakeando el token visible).
        // Frente 4 (tenant): el token apunta a esta invitation row → companyId fijado server-side,
        // el cliente NO puede manipularlo. Si el atacante cambia companyId en el URL, el endpoint
        // /invitation-verify ignora ese param (solo lee el token).
        String ctaUrl = (uniqueToken != null && !uniqueToken.isBlank())
                ? String.format(REGISTER_WITH_TOKEN_URL, uniqueToken)
                : REGISTER_URL;

        StringBuilder body = new StringBuilder();

        // Heading — heading() escapes the text internally; pass raw string
        body.append(BaseEmailLayout.heading(
                "¡Te invitaron a unirte a " + safeCompany + "!"));

        // Intro paragraph — paragraph() also escapes; use raw text only.
        // Separate paragraph avoids injecting HTML tags that would get double-escaped.
        body.append(BaseEmailLayout.paragraph(
                "Recibiste una invitación para ser " + roleLabel + " en "
                        + safeCompany + ". "
                        + "Para aceptarla o rechazarla, primero creá tu cuenta gratuita en VINDA."));

        // Info box with invitation details.
        // NOTE: detailRow() calls escapeHtml() on both label AND value internally — pass raw strings.
        // Do NOT pre-escape values here or they will be double-encoded (& → &amp;amp;).
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Empresa", safeCompany));
        // Multi-rol: roleLabel ya contiene el label legible correcto (ej: "profesional y supervisor").
        // Capitalizar la primera letra para presentación en el infoBox.
        String roleLabelDisplay = roleLabel.isEmpty() ? "Profesional"
                : Character.toUpperCase(roleLabel.charAt(0)) + roleLabel.substring(1);
        details.append(BaseEmailLayout.detailRow("Rol ofrecido", roleLabelDisplay));
        if (inviterEmail != null && !inviterEmail.isBlank()) {
            details.append(BaseEmailLayout.detailRow("Enviado por", inviterEmail));
        }
        details.append(BaseEmailLayout.detailRow("Válida por", expiryDays + " días"));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        // Optional personal message from inviter — paragraph() escapes internally
        if (customMessage != null && !customMessage.isBlank()) {
            body.append(BaseEmailLayout.paragraph(
                    "Mensaje personal: " + customMessage.trim()));
        }

        // Step explanation: create account → see invitation notification → accept/reject
        body.append(BaseEmailLayout.paragraph(
                "Una vez que creés tu cuenta con este mismo email, la invitación va a aparecer "
                        + "automáticamente en tus notificaciones para que puedas decidir."));

        // CTA button
        body.append(BaseEmailLayout.ctaButton("Crear cuenta en VINDA", ctaUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Si no esperabas esta invitación, podés ignorar este email. "
                        + "Solo aparecerá la invitación si creás una cuenta con este mismo email."));

        return BaseEmailLayout.wrap(
                "Tenés una invitación de " + safeCompany + " — creá tu cuenta para responder",
                body.toString());
    }
}
