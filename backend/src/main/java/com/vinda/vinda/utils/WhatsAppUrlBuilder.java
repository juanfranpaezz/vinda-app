package com.vinda.vinda.utils;

import com.vinda.vinda.model.entity.Appointment;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Construye URLs de click-to-WhatsApp (wa.me) para el flujo de confirmación manual (V1.0 Laura).
 *
 * Uso principal: panel SUPERVISOR (Andy) → botón WA al cliente con mensaje pre-relleno.
 * El mensaje incluye nombre del cliente, empresa, fecha, hora, profesional y servicio.
 *
 * SECURITY: no almacenar coordinatorWhatsapp en logs — usar solo en URLs generadas bajo request.
 * R-46: patrones de URL y encoding son non-obvious; ver javadoc de cada método.
 */
@Slf4j
@UtilityClass
public class WhatsAppUrlBuilder {

    private static final String WA_BASE_URL = "https://wa.me/";

    // DateTimeFormatter para mostrar fechas al usuario en formato legible argentino (DD/MM/YYYY).
    // No locale-dependent: hardcoded para consistencia independientemente de JVM locale.
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    /**
     * Construye URL click-to-WhatsApp con mensaje pre-relleno.
     *
     * El número de teléfono debe estar en formato E.164 (ej: +5491112345678).
     * wa.me acepta el número SIN el prefijo '+' — lo removemos aquí.
     * El mensaje se URL-encoda con UTF-8 para soporte de caracteres especiales y emoji.
     *
     * Ejemplo resultado: "https://wa.me/5491112345678?text=Hola+Mar%C3%ADa..."
     *
     * @param e164Phone número en formato E.164, ej "+5491112345678"
     * @param prefilledMessage mensaje libre para pre-rellenar el chat WA
     * @return URL wa.me lista para usar en href/window.open. Null si phone es inválido.
     */
    public static String buildClickToWaUrl(String e164Phone, String prefilledMessage) {
        if (e164Phone == null || e164Phone.isBlank()) {
            log.warn("[WhatsAppUrlBuilder] e164Phone vacío — no se puede construir URL");
            return null;
        }

        // Remover '+' inicial: wa.me/5491112345678 (sin +)
        String phoneDigits = e164Phone.startsWith("+") ? e164Phone.substring(1) : e164Phone;

        // Validación básica: solo dígitos, entre 7 y 15 caracteres (ITU-T E.164)
        if (!phoneDigits.matches("[0-9]{7,15}")) {
            log.warn("[WhatsAppUrlBuilder] phoneDigits inválido para wa.me: '{}'", phoneDigits);
            return null;
        }

        if (prefilledMessage == null || prefilledMessage.isBlank()) {
            return WA_BASE_URL + phoneDigits;
        }

        // URLEncoder.encode usa '+' para espacios por defecto en application/x-www-form-urlencoded.
        // wa.me acepta '%20' o '+' para espacios — usamos encode con UTF-8 (estándar WhatsApp).
        String encodedMessage = URLEncoder.encode(prefilledMessage, StandardCharsets.UTF_8);
        return WA_BASE_URL + phoneDigits + "?text=" + encodedMessage;
    }

    /**
     * Construye el mensaje pre-relleno dinámico para el botón WA de Andy → cliente.
     *
     * El mensaje incluye: nombre del cliente, nombre de la empresa, fecha, hora,
     * nombre del profesional (si aplica), nombre del servicio (si aplica).
     *
     * Template criollo: "Hola {clientName}, te escribo de {companyName} por tu reserva
     * del {date} a las {time}{professional}{service}."
     *
     * IMPORTANTE: NO incluir datos sensibles (DNI, email, WA del cliente) en el mensaje.
     * El propósito es solo contextualizar el turno para que la coordinadora no tenga
     * que buscar los datos manualmente.
     *
     * @param appointment turno PENDING del flujo manual
     * @return mensaje listo para URL-encoding. Nunca null (fallback a mensaje genérico).
     */
    public static String buildPrefilledMessage(Appointment appointment) {
        // FIX-F-CRIT-B (Marketing CR3 2026-05-22): edge case fallback NO debe mencionar
        // "VINDA" — el cliente (María) escribe a Laura/Andy, no al SaaS. Si appointment
        // viene null (caso defensivo), mensaje genérico SIN nombre de plataforma.
        if (appointment == null) {
            return "Hola, te escribo por tu reserva.";
        }

        String clientName = appointment.getClientName();
        if (clientName == null || clientName.isBlank()) clientName = "cliente";

        // FIX-F-CRIT-B: si companyName falta, omitir empresa en el mensaje (NO usar "VINDA"
        // ni "nuestro equipo" como antes — el cliente espera contacto del negocio, no del SaaS).
        String companyName = appointment.getCompany() != null
                ? appointment.getCompany().getName()
                : null;

        // Coordinadora puede tener un nombre configurable — usar coordinatorName si disponible
        String coordinatorName = appointment.getCompany() != null
                ? appointment.getCompany().getCoordinatorName()
                : null;

        StringBuilder sb = new StringBuilder();
        sb.append("Hola ").append(clientName).append(", te escribo");
        if (companyName != null && !companyName.isBlank()) {
            sb.append(" de ").append(companyName);
        }
        sb.append(" por tu reserva");

        // Fecha y hora — si están disponibles
        if (appointment.getDate() != null) {
            sb.append(" del ").append(appointment.getDate().format(DATE_FORMATTER));
        }
        if (appointment.getStartTime() != null) {
            sb.append(" a las ").append(appointment.getStartTime().format(TIME_FORMATTER));
        }

        // Nombre del profesional
        if (appointment.getProfessional() != null
                && appointment.getProfessional().getUserAccount() != null
                && appointment.getProfessional().getUserAccount().getFullName() != null) {
            sb.append(" con ").append(appointment.getProfessional().getUserAccount().getFullName());
        }

        // Nombre del servicio
        if (appointment.getService() != null && appointment.getService().getName() != null) {
            sb.append(" (").append(appointment.getService().getName()).append(")");
        }

        sb.append(".");

        // Firma opcional con nombre de la coordinadora
        if (coordinatorName != null && !coordinatorName.isBlank()) {
            sb.append(" Soy ").append(coordinatorName).append(".");
        }

        return sb.toString();
    }
}
