package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;

/**
 * Genera el link de pago MP para el saldo restante de un turno.
 *
 * <p>Separado de MercadoPagoPaymentService para mantener responsabilidades claras:
 * - MercadoPagoPaymentService → cobro inicial (seña) al momento de reserva.
 * - RemainingPaymentLinkService → cobro del saldo restante (LF-2), disparado
 *   automáticamente por RemainingPaymentDeadlineScheduler X horas antes del turno.
 *
 * <p>Idempotente: si ya existe remainingMpPreferenceId en el turno, no genera uno nuevo.
 * Garantiza que el link se puede re-enviar sin duplicar el cobro.
 *
 * (LF-2 2026-04-28)
 */
public interface RemainingPaymentLinkService {

    /**
     * Genera un link de pago MP para el saldo restante del turno y lo persiste en el appointment.
     *
     * <p>Idempotente: si appointment.remainingMpPreferenceId != null, retorna el link existente
     * sin crear una nueva preferencia en MP.
     *
     * <p>Pre-condiciones:
     * - appointment.remainingAmount != null y > 0
     * - company tiene PaymentIntegration MP activa
     *
     * <p>Post-condiciones:
     * - appointment.remainingMpPreferenceId seteado
     * - appointment.remainingPaymentStatus = PENDING
     *
     * @param appointment Turno con remainingAmount calculado
     * @param baseUrl     URL base de la app (para backUrls de MP)
     * @return URL de checkout MP para el saldo restante
     */
    String generateRemainingPaymentLink(Appointment appointment, String baseUrl);

    /**
     * Verifica si el turno requiere generación de link de saldo restante.
     *
     * <p>Retorna true cuando:
     * - remainingAmount != null y > 0
     * - remainingPaymentStatus == null (no generado aún)
     * - appointment.getStartAt() > now (turno aún no pasó)
     *
     * @param appointment Turno a evaluar
     * @return true si debe generarse el link de cobro restante
     */
    boolean requiresRemainingPaymentLink(Appointment appointment);

    /**
     * Reconstruye la URL de checkout MP a partir de un preferenceId ya almacenado.
     *
     * <p>Usado por el endpoint "Mis pendientes de pago" (LF-2 2026-05-08) para devolver
     * la URL sin llamar a la API de MP ni modificar el turno.
     * Solo válido cuando appointment.remainingMpPreferenceId != null.
     *
     * @param preferenceId el ID de preferencia MP ya almacenado en el turno
     * @return URL de checkout MP (sandbox o prod según configuración del servidor)
     */
    String buildCheckoutUrl(String preferenceId);
}
