package com.vinda.vinda.service.notification.template;

/**
 * Shared HTML email layout for all VINDA transactional emails.
 *
 * Design principles:
 * - Table-based layout (maximum email client compatibility)
 * - Inline CSS only (Gmail, Outlook, Apple Mail strip external CSS)
 * - Mobile-responsive via max-width + percentage widths
 * - Brand colors: navy #0f3a5a primary, white card, #f4f6f8 background
 * - 44px minimum CTA height for touch targets
 * - System font stack (-apple-system, BlinkMacSystemFont, Segoe UI…)
 *
 * Usage:
 *   String html = BaseEmailLayout.wrap(
 *       "Turno confirmado",        // preheader (email preview text)
 *       bodyHtml                   // inner HTML for the card content area
 *   );
 */
public final class BaseEmailLayout {

    // ── Brand palette ──────────────────────────────────────────────────────────
    private static final String COLOR_NAVY   = "#0f3a5a";
    private static final String COLOR_WHITE  = "#ffffff";
    private static final String COLOR_BG     = "#f0f4f8";
    private static final String COLOR_TEXT   = "#1a1a2e";
    private static final String COLOR_MUTED  = "#64748b";
    private static final String COLOR_BORDER = "#e2e8f0";

    // ── Typography ─────────────────────────────────────────────────────────────
    private static final String FONT_STACK =
            "-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif";

    private BaseEmailLayout() { /* utility class */ }

    /**
     * Wraps arbitrary body HTML in the full branded email layout.
     *
     * @param preheader  Short preview text shown in email clients before opening (~90 chars).
     *                   Hidden from the rendered email body.
     * @param bodyHtml   The inner content (rows/cells) to embed inside the white card.
     *                   Each piece of content should be wrapped in {@code <tr><td>…</td></tr>}.
     * @return           Complete HTML string ready to send as text/html.
     */
    public static String wrap(String preheader, String bodyHtml) {
        return "<!DOCTYPE html>\n"
            + "<html lang=\"es\" xmlns=\"http://www.w3.org/1999/xhtml\">\n"
            + "<head>\n"
            + "  <meta charset=\"UTF-8\">\n"
            + "  <meta name=\"viewport\" content=\"width=device-width,initial-scale=1.0\">\n"
            + "  <meta http-equiv=\"X-UA-Compatible\" content=\"IE=edge\">\n"
            + "  <title>VINDA</title>\n"
            + "</head>\n"
            + "<body style=\"margin:0;padding:0;background-color:" + COLOR_BG + ";"
            +   "font-family:" + FONT_STACK + ";-webkit-text-size-adjust:100%;\">\n"
            // Hidden preheader text (preview in inbox)
            + "  <div style=\"display:none;max-height:0;overflow:hidden;mso-hide:all;"
            +   "font-size:1px;color:" + COLOR_BG + ";line-height:1px;\">"
            + escapeHtml(preheader)
            + "  </div>\n"
            // Outer wrapper table
            + "  <table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"\n"
            + "         style=\"background-color:" + COLOR_BG + ";padding:40px 16px;\">\n"
            + "    <tr>\n"
            + "      <td align=\"center\">\n"
            // Inner constrained table (600px max)
            + "        <table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"\n"
            + "               style=\"max-width:600px;width:100%;\">\n"
            // ── HEADER ────────────────────────────────────────────────────────
            + "          <tr>\n"
            + "            <td align=\"center\" style=\"padding:0 0 28px 0;\">\n"
            + "              <span style=\"font-size:26px;font-weight:800;color:" + COLOR_NAVY + ";"
            +                 "letter-spacing:-0.5px;\">"
            + "VINDA</span>\n"
            + "            </td>\n"
            + "          </tr>\n"
            // ── CARD ──────────────────────────────────────────────────────────
            + "          <tr>\n"
            + "            <td style=\"background-color:" + COLOR_WHITE + ";"
            +               "border-radius:12px;"
            +               "padding:40px 40px 36px 40px;"
            +               "box-shadow:0 1px 4px rgba(0,0,0,0.07);"
            +               "\">\n"
            + "              <table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\">\n"
            + bodyHtml
            + "              </table>\n"
            + "            </td>\n"
            + "          </tr>\n"
            // ── FOOTER ────────────────────────────────────────────────────────
            // R-EMAIL-04: physical address required by CAN-SPAM for commercial email;
            // improves legal posture for AR recipients and reduces SpamAssassin MISSING_HEADERS penalty.
            // Unsubscribe hint is mandatory for recurring/reminder emails (legal grey area, good practice).
            // T-E (CEO directive 2026-05-08): footer legal completo per Ley 25.326 + AAIP.
            //   Razón social: Juan Francisco Páez (persona física monotributista — VINDA es marca comercial INPI).
            //   Domicilio fiscal: Arenales 2808, Mar del Plata, BA, CP 7600.
            //   (CEO 2026-05-09: unificado a Arenales 2808 — coincide con PrivacyPolicy.jsx + TermsOfService.jsx
            //   que ya lo declaraban; el valor previo "Entre Ríos 2551" introducido en T-E quedaba inconsistente).
            //   Email contacto legal AAIP: vindaappteam@gmail.com.
            //   Jurisdicción AAIP: Mar del Plata, Buenos Aires.
            //   Categoría monotributo: pendiente confirmación CEO (placeholder no bloqueante visual).
            + "          <tr>\n"
            + "            <td align=\"center\" style=\"padding:28px 0 0 0;\">\n"
            + "              <p style=\"font-size:12px;color:" + COLOR_MUTED + ";margin:0 0 6px 0;\">"
            +               "VINDA — Tu agenda inteligente</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0 0 4px 0;\">"
            +               "Juan Francisco Páez — CUIT 20-45500278-9 — Monotributo Cat. A</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0 0 4px 0;\">"
            +               "Domicilio: Arenales 2808, Mar del Plata, Buenos Aires, Argentina (CP 7600)</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0 0 4px 0;\">"
            +               "Marca registrada INPI Cl.42 / Cl.35 — Jurisdicción AAIP: Mar del Plata, Buenos Aires</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0 0 4px 0;\">"
            +               "Recibiste este email porque tenés una cuenta en VINDA. "
            +               "Si no fuiste vos, ignorá este mensaje.</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0;\">"
            +               "Para dejar de recibir estos recordatorios, "
            +               "escribí a <a href=\"mailto:vindaappteam@gmail.com\" "
            +               "style=\"color:" + COLOR_MUTED + ";\">vindaappteam@gmail.com</a></p>\n"
            + "            </td>\n"
            + "          </tr>\n"
            + "        </table>\n"
            + "      </td>\n"
            + "    </tr>\n"
            + "  </table>\n"
            + "</body>\n"
            + "</html>";
    }

    /**
     * Variant of {@link #wrap(String, String)} for owner-facing emails (company creation, etc.).
     *
     * Difference: the footer context line says "Recibiste este email porque creaste una empresa en VINDA.
     * Si no fuiste vos quien creó esta empresa, ignorá este email."
     * This is more accurate than the generic "cuenta" copy used in consumer-facing emails.
     *
     * Q6=B (2026-05-09 CEO vote): only owner welcome uses this variant; all other templates
     * continue with wrap() unchanged. Chosen approach: separate method (over param or override)
     * to avoid changing the existing call sites and keep the footers isolated.
     *
     * @param preheader  Short preview text (~90 chars)
     * @param bodyHtml   Inner card content
     * @return Complete HTML ready to send as text/html
     */
    public static String wrapForOwner(String preheader, String bodyHtml) {
        return "<!DOCTYPE html>\n"
            + "<html lang=\"es\" xmlns=\"http://www.w3.org/1999/xhtml\">\n"
            + "<head>\n"
            + "  <meta charset=\"UTF-8\">\n"
            + "  <meta name=\"viewport\" content=\"width=device-width,initial-scale=1.0\">\n"
            + "  <meta http-equiv=\"X-UA-Compatible\" content=\"IE=edge\">\n"
            + "  <title>VINDA</title>\n"
            + "</head>\n"
            + "<body style=\"margin:0;padding:0;background-color:" + COLOR_BG + ";"
            +   "font-family:" + FONT_STACK + ";-webkit-text-size-adjust:100%;\">\n"
            + "  <div style=\"display:none;max-height:0;overflow:hidden;mso-hide:all;"
            +   "font-size:1px;color:" + COLOR_BG + ";line-height:1px;\">"
            + escapeHtml(preheader)
            + "  </div>\n"
            + "  <table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"\n"
            + "         style=\"background-color:" + COLOR_BG + ";padding:40px 16px;\">\n"
            + "    <tr>\n"
            + "      <td align=\"center\">\n"
            + "        <table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"\n"
            + "               style=\"max-width:600px;width:100%;\">\n"
            + "          <tr>\n"
            + "            <td align=\"center\" style=\"padding:0 0 28px 0;\">\n"
            + "              <span style=\"font-size:26px;font-weight:800;color:" + COLOR_NAVY + ";"
            +                 "letter-spacing:-0.5px;\">"
            + "VINDA</span>\n"
            + "            </td>\n"
            + "          </tr>\n"
            + "          <tr>\n"
            + "            <td style=\"background-color:" + COLOR_WHITE + ";"
            +               "border-radius:12px;"
            +               "padding:40px 40px 36px 40px;"
            +               "box-shadow:0 1px 4px rgba(0,0,0,0.07);"
            +               "\">\n"
            + "              <table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\">\n"
            + bodyHtml
            + "              </table>\n"
            + "            </td>\n"
            + "          </tr>\n"
            // ── FOOTER (owner variant) ─────────────────────────────────────────────
            // Q6=B (2026-05-09): "esta empresa" en lugar de "esta cuenta" para contexto de owner.
            // R-EMAIL-04: physical address required by CAN-SPAM; same fiscal data as wrap().
            + "          <tr>\n"
            + "            <td align=\"center\" style=\"padding:28px 0 0 0;\">\n"
            + "              <p style=\"font-size:12px;color:" + COLOR_MUTED + ";margin:0 0 6px 0;\">"
            +               "VINDA — Tu agenda inteligente</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0 0 4px 0;\">"
            +               "Juan Francisco Páez — CUIT 20-45500278-9 — Monotributo Cat. A</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0 0 4px 0;\">"
            +               "Domicilio: Arenales 2808, Mar del Plata, Buenos Aires, Argentina (CP 7600)</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0 0 4px 0;\">"
            +               "Marca registrada INPI Cl.42 / Cl.35 — Jurisdicción AAIP: Mar del Plata, Buenos Aires</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0 0 4px 0;\">"
            +               "Recibiste este email porque creaste una empresa en VINDA. "
            +               "Si no fuiste vos quien creó esta empresa, ignorá este email.</p>\n"
            + "              <p style=\"font-size:11px;color:" + COLOR_MUTED + ";margin:0;\">"
            +               "Para consultas, escribí a <a href=\"mailto:vindaappteam@gmail.com\" "
            +               "style=\"color:" + COLOR_MUTED + ";\">vindaappteam@gmail.com</a></p>\n"
            + "            </td>\n"
            + "          </tr>\n"
            + "        </table>\n"
            + "      </td>\n"
            + "    </tr>\n"
            + "  </table>\n"
            + "</body>\n"
            + "</html>";
    }

    // ── Reusable HTML building blocks ─────────────────────────────────────────

    /**
     * Large heading row (e.g. "¡Tu turno está confirmado!").
     */
    public static String heading(String text) {
        return "<tr>\n"
            + "  <td style=\"font-size:20px;font-weight:700;color:" + COLOR_TEXT + ";"
            +   "padding-bottom:16px;line-height:1.3;\">"
            + escapeHtml(text)
            + "  </td>\n"
            + "</tr>\n";
    }

    /**
     * Body paragraph row.
     */
    public static String paragraph(String text) {
        return "<tr>\n"
            + "  <td style=\"font-size:15px;color:" + COLOR_MUTED + ";"
            +   "line-height:1.6;padding-bottom:16px;\">"
            + escapeHtml(text)
            + "  </td>\n"
            + "</tr>\n";
    }

    /**
     * A detail row — used for appointment info (label: value pairs).
     * Labels in small muted caps, values in normal text.
     */
    public static String detailRow(String label, String value) {
        return "<tr>\n"
            + "  <td style=\"padding-bottom:10px;\">\n"
            + "    <span style=\"font-size:11px;font-weight:600;color:" + COLOR_MUTED + ";"
            +       "text-transform:uppercase;letter-spacing:0.5px;\">"
            + escapeHtml(label) + ":&nbsp;</span>"
            + "<span style=\"font-size:15px;color:" + COLOR_TEXT + ";font-weight:500;\">"
            + escapeHtml(value) + "</span>\n"
            + "  </td>\n"
            + "</tr>\n";
    }

    /**
     * A horizontal rule / spacer between sections.
     */
    public static String divider() {
        return "<tr>\n"
            + "  <td style=\"border-top:1px solid " + COLOR_BORDER + ";"
            +   "padding:20px 0 20px 0;font-size:0;line-height:0;\">&nbsp;</td>\n"
            + "</tr>\n";
    }

    /**
     * Primary CTA button (navy background, white text).
     * Minimum 44px height for touch targets.
     *
     * H-1 (2026-05-11): url se escapa con escapeHtml() ANTES de interpolar en href="...".
     * Esta es la segunda capa de defensa (la primera es MeetingUrlValidator que rechaza chars XSS
     * en path/query/fragment). Si un URL llegara con < > " ' en algún path, este escape los
     * neutraliza antes de que el cliente de email los interprete como HTML. Defensa en profundidad.
     */
    public static String ctaButton(String label, String url) {
        return "<tr>\n"
            + "  <td align=\"center\" style=\"padding:8px 0 24px 0;\">\n"
            + "    <a href=\"" + escapeHtml(url) + "\"\n"
            + "       style=\"display:inline-block;"
            +         "background-color:" + COLOR_NAVY + ";"
            +         "color:" + COLOR_WHITE + ";"
            +         "font-size:15px;font-weight:600;"
            +         "text-decoration:none;"
            +         "padding:14px 36px;"
            +         "border-radius:8px;"
            +         "min-height:44px;"
            +         "line-height:1.5;"
            +         "letter-spacing:0.2px;"
            +         "\">"
            + escapeHtml(label)
            + "    </a>\n"
            + "  </td>\n"
            + "</tr>\n";
    }

    /**
     * Secondary/ghost CTA button (navy border, navy text, white background).
     *
     * H-1 (2026-05-11): mismo escape de url aplicado por simetría con ctaButton.
     * Ver comentario en ctaButton para justificación completa.
     */
    public static String secondaryButton(String label, String url) {
        return "<tr>\n"
            + "  <td align=\"center\" style=\"padding:4px 0 20px 0;\">\n"
            + "    <a href=\"" + escapeHtml(url) + "\"\n"
            + "       style=\"display:inline-block;"
            +         "background-color:" + COLOR_WHITE + ";"
            +         "color:" + COLOR_NAVY + ";"
            +         "font-size:14px;font-weight:600;"
            +         "text-decoration:none;"
            +         "padding:12px 32px;"
            +         "border-radius:8px;"
            +         "border:2px solid " + COLOR_NAVY + ";"
            +         "min-height:44px;"
            +         "line-height:1.5;"
            +         "\">"
            + escapeHtml(label)
            + "    </a>\n"
            + "  </td>\n"
            + "</tr>\n";
    }

    /**
     * Small muted note row (e.g. "Si el botón no funciona, copiá este enlace:").
     */
    public static String note(String text) {
        return "<tr>\n"
            + "  <td style=\"font-size:13px;color:" + COLOR_MUTED + ";"
            +   "line-height:1.5;padding-bottom:10px;\">"
            + escapeHtml(text)
            + "  </td>\n"
            + "</tr>\n";
    }

    /**
     * Raw URL displayed as a breakable line (for fallback link copy).
     */
    public static String urlFallback(String url) {
        return "<tr>\n"
            + "  <td style=\"font-size:12px;color:#94a3b8;"
            +   "word-break:break-all;padding-bottom:16px;\">"
            + escapeHtml(url)
            + "  </td>\n"
            + "</tr>\n";
    }

    /**
     * Highlighted info box (light navy background).
     */
    public static String infoBox(String html) {
        return "<tr>\n"
            + "  <td style=\"background-color:#eef4f8;border-radius:8px;"
            +   "padding:16px 20px;margin-bottom:20px;\">\n"
            + "    <table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\">\n"
            + html
            + "    </table>\n"
            + "  </td>\n"
            + "</tr>\n";
    }

    // ── Utility ───────────────────────────────────────────────────────────────

    /** Minimal HTML escaping for user-supplied strings in email content. */
    public static String escapeHtml(String text) {
        if (text == null) return "";
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }
}
