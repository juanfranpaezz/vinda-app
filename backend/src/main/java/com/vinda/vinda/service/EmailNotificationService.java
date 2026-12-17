package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.AppointmentActor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Servicio para envío de notificaciones por email sobre eventos de turnos.
 *
 * NOTA: Esta interface está separada del nuevo sistema de notificaciones en tiempo real
 * (RealTimeNotificationService) para mantener retrocompatibilidad.
 *
 * Aplica Interface Segregation Principle - define solo métodos para notificaciones por email.
 */
public interface EmailNotificationService {

    /**
     * Envía notificación por email cuando se crea un turno.
     *
     * @param appointment Turno creado
     */
    void sendAppointmentCreated(Appointment appointment);

    /**
     * Envía notificación por email cuando se reagenda un turno.
     *
     * @param appointment Turno reagendado
     * @param oldStartAt Fecha/hora de inicio anterior
     * @param oldEndAt Fecha/hora de fin anterior
     */
    void sendAppointmentRescheduled(Appointment appointment, LocalDateTime oldStartAt, LocalDateTime oldEndAt);

    /**
     * Envía notificación por email cuando se cancela un turno.
     *
     * @param appointment Turno cancelado
     * @param cancelledBy Rol del usuario que canceló
     */
    void sendAppointmentCancelled(Appointment appointment, AppointmentActor cancelledBy);

    /**
     * Envía recordatorio por email al cliente N horas antes del turno.
     * Falla silenciosamente (log error, no exception) para no bloquear el scheduler.
     *
     * @param appointment Turno a recordar
     * @param hoursBefore Horas antes del turno (usado para el asunto/heading del email)
     */
    void sendAppointmentReminder(Appointment appointment, int hoursBefore);

    /**
     * N-35: Envía notificación por email al profesional cuando se crea un nuevo turno.
     * Falla silenciosamente para no bloquear el flujo principal.
     *
     * @param appointment Turno creado
     */
    void sendAppointmentCreatedToProfessional(Appointment appointment);

    /**
     * Envía confirmación de turno a un cliente walk-in por email.
     * Solo se invoca cuando el negocio activa sendEmailConfirmation=true y el walk-in tiene email.
     * Falla silenciosamente para no bloquear el flujo principal.
     *
     * @param recipientEmail Email del walk-in
     * @param appointment    Turno confirmado
     */
    void sendWalkInConfirmation(String recipientEmail, Appointment appointment);

    // ── Trial expiry billing emails (D3 2026-04-19) ──────────────────────────

    /**
     * Envía email recordatorio al owner cuando quedan 7 días de prueba (día 23).
     * Sender: billing@vinda.app. Tono informativo — una semana es suficiente tiempo.
     * Falla silenciosamente para no bloquear el scheduler.
     *
     * @param company Empresa en estado TRIAL con trialEndsAt próximo
     */
    void sendTrialReminder7Days(Company company);

    /**
     * Envía email recordatorio al owner cuando quedan 3 días de prueba (día 28).
     * Sender: billing@vinda.app. Falla silenciosamente para no bloquear el scheduler.
     *
     * @param company Empresa en estado TRIAL con trialEndsAt próximo
     */
    void sendTrialReminder3Days(Company company);

    /**
     * Envía email recordatorio al owner en el último día de prueba (día 30).
     * Sender: billing@vinda.app. Falla silenciosamente para no bloquear el scheduler.
     *
     * @param company Empresa en estado TRIAL con trialEndsAt=mañana
     */
    void sendTrialReminderLastDay(Company company);

    /**
     * Envía email de suspensión al owner cuando el trial expiró (día 31+).
     * Sender: billing@vinda.app. Falla silenciosamente para no bloquear el scheduler.
     *
     * @param company Empresa recién suspendida (subscriptionStatus ya actualizado a SUSPENDED)
     */
    void sendTrialSuspended(Company company);

    /**
     * B04 (2026-04-21): notifica al owner que su reactivación fue confirmada por MP y la cuenta
     * volvió a ACTIVE. Disparado desde el webhook handler cuando PENDING_PAYMENT → ACTIVE.
     * Sender: billing@vinda.app. Falla silenciosamente para no bloquear el webhook.
     *
     * @param company Empresa recién reactivada (subscriptionStatus ya actualizado a ACTIVE)
     */
    void sendSubscriptionActivated(Company company);

    // ── Professional invitation emails (Caso B — invitee has no VINDA account) ──

    /**
     * Caso B: Sends an invitation email to a recipient who does NOT have a VINDA account.
     * The email explains they received an invitation and provides a CTA to create an account.
     * After registration with the same email, the system detects pending invitations automatically.
     *
     * Fails silently — invitation was already persisted before this call.
     *
     * @param recipientEmail email of the invited person (no VINDA account)
     * @param companyName    name of the company issuing the invitation
     * @param inviterEmail   email of the owner/supervisor who sent the invitation (display only)
     * @param role           target role: "PROFESSIONAL" or "SUPERVISOR"
     * @param expiryDays     days until the invitation expires
     * @param customMessage  optional personalised message; null means no message box in email
     * @param uniqueToken    UUID cripto-seguro que firma la posesión del email — solo viaja
     *                       en el href del CTA "Crear cuenta" para que post-click la cuenta
     *                       se cree con email bloqueado + skip verify-email. Null tolerado
     *                       para retrocompat (template lo omite del URL → flow normal verify).
     */
    void sendProfessionalInvitationToNewUser(String recipientEmail, String companyName,
                                              String inviterEmail, String role,
                                              long expiryDays, String customMessage,
                                              String uniqueToken);

    // ── Owner lifecycle emails ────────────────────────────────────────────────

    /**
     * Envía email de bienvenida al owner tras creación exitosa de empresa.
     *
     * Trigger: AuthController.completeCompanySetup() post company-create, solo si owner.isEmailVerified() == true.
     * Defense-in-depth (R-46): el wizard upstream bloquea creación de empresa sin email
     * verificado; este guard confirma la invariante. (CEO 2026-05-09: "técnicamente A y B son lo mismo").
     * Falla silenciosamente para no bloquear el flujo de creación de empresa.
     *
     * @param ownerEmail    email del owner
     * @param ownerName     nombre completo del owner (para el saludo)
     * @param companyName   nombre de la empresa creada
     * @param planName      nombre del plan activo (puede ser null si no se conoce en este punto)
     * @param companyId     id de la empresa (para generar el link de reservas en el email; null tolerado)
     * @param isProfessional true si el owner es también profesional individual
     */
    void sendOwnerWelcome(String ownerEmail, String ownerName, String companyName,
                          String planName, Long companyId, boolean isProfessional);

    // ── Consumer lifecycle emails ─────────────────────────────────────────────

    /**
     * Envía email de bienvenida al consumer tras verificación OTP exitosa.
     * Falla silenciosamente para no bloquear el flujo de registro.
     *
     * @param consumerEmail email del consumer verificado
     * @param consumerName  nombre completo del consumer
     */
    void sendConsumerWelcome(String consumerEmail, String consumerName);

    /**
     * Notifica al consumer que un negocio le otorgó acceso.
     * Falla silenciosamente.
     *
     * @param consumerEmail email del consumer
     * @param consumerName  nombre completo del consumer
     * @param businessName  nombre del negocio que otorgó acceso
     */
    void sendConsumerPermissionGranted(String consumerEmail, String consumerName, String businessName);

    /**
     * Notifica al consumer que un negocio revocó su acceso.
     * Ley 25.326: deber de informar cambios en el tratamiento de datos.
     * Falla silenciosamente.
     *
     * @param consumerEmail email del consumer
     * @param consumerName  nombre completo del consumer
     * @param businessName  nombre del negocio que revocó el acceso
     */
    void sendConsumerPermissionRevoked(String consumerEmail, String consumerName, String businessName);

    /**
     * Confirma al consumer la revocación de su propio consentimiento.
     * LEGAL MANDATORY — Ley 25.326 Art. 16 (Argentina): el responsable del tratamiento
     * debe confirmar por escrito el ejercicio del derecho de cancelación.
     * Falla silenciosamente (log error, no exception).
     *
     * @param consumerEmail    email del consumer
     * @param consumerName     nombre completo del consumer
     * @param businessName     nombre del negocio del que revocó consentimiento
     * @param auditTrailNumber número de referencia del registro (puede ser null en V1)
     */
    void sendConsumerRevocationNotice(String consumerEmail, String consumerName,
                                      String businessName, String auditTrailNumber);

    /**
     * Confirma al consumer la vinculación con un negocio (primer GRANT).
     * Falla silenciosamente.
     *
     * @param consumerEmail email del consumer
     * @param consumerName  nombre completo del consumer
     * @param businessName  nombre del negocio vinculado
     */
    void sendConsumerLinkConfirmation(String consumerEmail, String consumerName, String businessName);

    // ── Payment notification emails (LF-3 2026-04-28 — V1.0 EMAIL ONLY) ─────
    // Anti-pattern: NO WhatsApp sends here (CEO directiva Punto 2=A 2026-04-28).

    /**
     * LF-3: Notifica al cliente que su seña (depósito inicial) fue confirmada por MercadoPago.
     * Falla silenciosamente — el webhook ya actualizó el estado del turno antes de llamar esto.
     *
     * @param appointment   turno cuya seña fue confirmada
     * @param depositAmount monto cobrado como seña
     * @param remainingAmount saldo restante a cobrar (null = pago 100% de una vez)
     */
    void sendDepositPaymentSuccess(Appointment appointment, BigDecimal depositAmount, BigDecimal remainingAmount);

    /**
     * LF-3: Notifica al cliente que el saldo restante de su turno fue confirmado por MercadoPago.
     * Falla silenciosamente — el webhook ya actualizó el estado del turno antes de llamar esto.
     *
     * @param appointment turno cuyo saldo restante fue confirmado
     * @param amountPaid  monto del saldo cobrado
     */
    void sendRemainingPaymentSuccess(Appointment appointment, BigDecimal amountPaid);

    /**
     * LF-3: Notifica al CLIENTE que el cobro del saldo restante FALLÓ.
     * Falla silenciosamente — el webhook ya marcó el estado como REJECTED antes de llamar esto.
     *
     * @param appointment   turno cuyo saldo restante no pudo cobrarse
     * @param pendingAmount monto que no fue cobrado
     */
    void sendRemainingPaymentFailedToClient(Appointment appointment, BigDecimal pendingAmount);

    /**
     * LF-3: Alerta al OWNER que el cobro del saldo restante de un cliente FALLÓ.
     * Owner alert: revenue en riesgo — Laura necesita saber y decidir qué hacer.
     * Usa billing@vinda.app como sender para que Laura distinga del email de turnos.
     * Falla silenciosamente — no debe bloquear el webhook.
     *
     * @param appointment   turno cuyo saldo restante no pudo cobrarse
     * @param failedAmount  monto que no fue cobrado
     */
    void sendRemainingPaymentFailedToOwner(Appointment appointment, BigDecimal failedAmount);

    /**
     * LF-2: Envía el link de pago del saldo restante al cliente.
     * Disparado por RemainingPaymentDeadlineScheduler cuando detecta que es hora de cobrar.
     * Falla silenciosamente — el link ya fue persistido en la DB antes de llamar esto.
     *
     * @param appointment turno cuyo saldo restante debe cobrarse
     * @param paymentUrl  URL de checkout MP para el saldo restante
     */
    void sendRemainingPaymentLinkToClient(Appointment appointment, String paymentUrl);

    /**
     * LF-2: Notifica al cliente que su turno fue cancelado por falta de pago del saldo restante.
     * Disparado por RemainingPaymentDeadlineScheduler en modo AUTO_CANCEL.
     * Falla silenciosamente — el turno ya fue cancelado antes de llamar esto.
     *
     * @param appointment turno cancelado por falta de pago
     */
    void sendPaymentOverdueAutoCancelled(Appointment appointment);

    /**
     * LF-2: Alerta al OWNER que un turno quedó en PAYMENT_OVERDUE_PENDING (modo ALERT_OWNER).
     * El owner debe decidir si cancelar o mantener el turno manualmente.
     * Falla silenciosamente — el estado ya fue actualizado antes de llamar esto.
     *
     * @param appointment turno en estado PAYMENT_OVERDUE_PENDING
     */
    void sendPaymentOverdueAlertToOwner(Appointment appointment);

    /**
     * Flujo Laura (V1.0): notifica al cliente que su turno en modo confirmación manual
     * fue cancelado automáticamente por inactividad (timeout del coordinador).
     *
     * Se envía SOLO al cliente (no al owner — el owner deliberadamente no confirmó a tiempo).
     * El cliente puede volver a reservar.
     *
     * Falla silenciosamente — el turno ya fue cancelado antes de llamar esto.
     *
     * @param appointment turno PENDING que fue cancelado por expiración
     */
    void sendManualBookingExpired(Appointment appointment);

    /**
     * Flujo Laura (V1.0): notifica al owner/coordinador que hay un nuevo turno PENDING
     * esperando su confirmación manual.
     *
     * Falla silenciosamente — el turno ya fue guardado antes de llamar esto.
     *
     * @param appointment turno recién creado en estado PENDING con manualPendingConfirm=true
     */
    void sendManualBookingPendingNotification(Appointment appointment);

    /**
     * CM1 Bug F1 (CEO 2026-05-23 voto A): envía email al CLIENTE cuando la reserva
     * queda en PENDING manual (isManualPendingConfirm=true). Reemplaza el envío
     * incondicional de sendAppointmentCreated() que decía "Turno confirmado" — copy FALSO
     * porque la coordinadora aún no confirmó el turno.
     *
     * Subject: "Recibimos tu reserva — en proceso".
     * Body: usa Company.postBookingMessage del owner + datos del coordinador (WhatsApp
     * como TEXTO, NO link clickeable per UX-LOCK Sub-D).
     *
     * Trigger: AppointmentEventListener.handleAppointmentCreated() — branch
     * isManualPendingConfirm=true → dispatch este método en vez de sendAppointmentCreated.
     *
     * Falla silenciosamente — patrón fire-and-forget consistente con todos los lifecycle emails.
     *
     * @param appointment turno PENDING con manualPendingConfirm=true
     */
    void sendManualBookingTentative(Appointment appointment);
}
