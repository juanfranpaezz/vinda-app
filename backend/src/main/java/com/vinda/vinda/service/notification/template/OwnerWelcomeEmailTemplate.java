package com.vinda.vinda.service.notification.template;

import org.springframework.stereotype.Component;

/**
 * HTML email template for owner welcome after successful company creation.
 *
 * Scope: Q4=B (2026-05-09 CEO vote) — confirmation + plan chip + 3 onboarding tips + CTA panel.
 * Trigger: CompanyServiceImpl.create() post-save, only if owner.isEmailVerified() == true.
 * Recipient: company owner (ROLE_OWNER).
 *
 * Footer variant: uses BaseEmailLayout.wrapForOwner() which says "esta empresa" instead of
 * "esta cuenta" (Q6=B, 2026-05-09). Only the owner welcome uses this variant; other templates
 * continue with wrap() unchanged.
 */
@Component
public class OwnerWelcomeEmailTemplate {

    private static final String PANEL_URL = "https://vinda.app/owner/home";
    private static final String SERVICES_URL = "https://vinda.app/dashboard/services";
    private static final String HELP_URL = "https://vinda.app/ayuda";

    public String buildSubject(String ownerFirstName) {
        if (ownerFirstName != null && !ownerFirstName.isBlank()) {
            return "¡Bienvenido/a a VINDA, " + ownerFirstName.trim() + "!";
        }
        return "¡Tu empresa ya está activa en VINDA!";
    }

    /**
     * Builds the owner welcome email body.
     *
     * @param ownerName   full name of the owner (used for first-name greeting)
     * @param companyName name of the newly created company
     * @param planName    display name of the active plan (e.g. "Esencial"), or null if unknown
     * @param companyId   company id for dynamic booking link; null handled gracefully
     * @param isProfessional true if the owner is also a professional (individual account)
     * @return complete HTML string using BaseEmailLayout.wrapForOwner
     */
    public String buildBody(String ownerName, String companyName, String planName,
                            Long companyId, boolean isProfessional) {

        String displayName = (ownerName != null && !ownerName.isBlank())
                ? ownerName.trim()
                : "propietario";

        // Use first name only for greeting warmth
        String firstName = displayName.contains(" ")
                ? displayName.substring(0, displayName.indexOf(' '))
                : displayName;

        String safeCompanyName = (companyName != null && !companyName.isBlank())
                ? companyName.trim()
                : "tu empresa";

        String entityLabel = isProfessional ? "tu perfil profesional" : "tu empresa";

        StringBuilder body = new StringBuilder();

        // Greeting + confirmation
        body.append(BaseEmailLayout.heading("¡Hola, " + firstName + "! " + safeCompanyName + " ya está activa."));

        body.append(BaseEmailLayout.paragraph(
                "Creaste " + entityLabel + " en VINDA exitosamente. "
                + "Ya podés empezar a recibir reservas de tus clientes."));

        // Plan info box — only when plan is known
        if (planName != null && !planName.isBlank()) {
            StringBuilder details = new StringBuilder();
            details.append(BaseEmailLayout.detailRow("Empresa", safeCompanyName));
            details.append(BaseEmailLayout.detailRow("Plan", planName));
            details.append(BaseEmailLayout.detailRow("Trial", "30 días gratis"));
            body.append(BaseEmailLayout.infoBox(details.toString()));
        } else {
            StringBuilder details = new StringBuilder();
            details.append(BaseEmailLayout.detailRow("Empresa", safeCompanyName));
            details.append(BaseEmailLayout.detailRow("Estado", "Activa"));
            body.append(BaseEmailLayout.infoBox(details.toString()));
        }

        // Onboarding tips — Q4=B: 3 pasos cortos con links (subset del SetupComplete)
        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.heading("Tus próximos pasos"));

        // Tip 1: configurar turnos
        body.append(BaseEmailLayout.detailRow("1.", "Configurá tus turnos disponibles"));
        body.append(BaseEmailLayout.paragraph(
                "Sin turnos activos los clientes no pueden reservar. "
                + "Entrá a tu panel y usá el asistente de configuración."));

        // Tip 2: revisar servicios
        body.append(BaseEmailLayout.detailRow("2.", "Revisá tus servicios y precios"));
        body.append(BaseEmailLayout.paragraph(
                "Se creó un servicio por defecto \"Consulta General\". "
                + "Editalo con el nombre, duración y precio reales de tu negocio."));

        // Tip 3: compartir link
        // Edge case: si companyId es null, omitir el link específico de reservas (Ola 3 edge case #3)
        if (companyId != null) {
            String bookingUrl = "https://vinda.app/reservar/" + companyId;
            body.append(BaseEmailLayout.detailRow("3.", "Compartí tu link de reservas"));
            body.append(BaseEmailLayout.paragraph(
                    "Tu link personalizado es: " + bookingUrl
                    + " — envialo a tus clientes para que reserven directamente."));
        } else {
            body.append(BaseEmailLayout.detailRow("3.", "Compartí tu link de reservas"));
            body.append(BaseEmailLayout.paragraph(
                    "Desde el panel podés copiar tu link de reservas y enviarlo a tus clientes."));
        }

        body.append(BaseEmailLayout.divider());

        // Primary CTA
        body.append(BaseEmailLayout.ctaButton("Ir a mi panel", PANEL_URL));

        // Secondary button — guía completa
        body.append(BaseEmailLayout.secondaryButton("Ver guía completa", HELP_URL));

        // Q6=B: no hay note adicional aquí; el footer de wrapForOwner() ya dice "esta empresa"
        // y es la capa correcta para ese texto (no duplicar en el body).

        return BaseEmailLayout.wrapForOwner(
                "Tu empresa " + safeCompanyName + " ya está activa en VINDA",
                body.toString());
    }
}
