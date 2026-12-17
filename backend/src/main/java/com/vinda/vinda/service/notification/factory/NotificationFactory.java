package com.vinda.vinda.service.notification.factory;

import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Factory para obtener la estrategia correcta según el tipo de notificación.
 * 
 * Implementa Factory Pattern (GOF) - centraliza la creación/obtención de estrategias.
 * Usa Spring para inyectar las implementaciones de NotificationStrategy.
 * 
 * Ventajas:
 * - Desacopla el código cliente de las implementaciones concretas (Dependency Inversion - SOLID)
 * - Facilita agregar nuevos tipos sin modificar código existente (Open/Closed - SOLID)
 * - Centraliza la lógica de selección de estrategia
 * 
 * Para agregar un nuevo tipo de notificación:
 * 1. Crear nueva clase que implemente NotificationStrategy
 * 2. Anotar con @Component("nombreStrategy")
 * 3. Agregar al enum NotificationType
 * 4. Registrar en strategyMap en el constructor de esta factory
 */
@Slf4j
@Component
public class NotificationFactory {

    private final Map<NotificationType, NotificationStrategy> strategyMap;

    /**
     * Constructor con inyección de dependencias.
     * Spring inyecta automáticamente todas las implementaciones de NotificationStrategy.
     */
    @Autowired
    public NotificationFactory(
            @Qualifier("professionalInvitationStrategy") NotificationStrategy professionalInvitationStrategy,
            @Qualifier("appointmentReminderStrategy") NotificationStrategy appointmentReminderStrategy,
            @Qualifier("invitationAcceptedStrategy") NotificationStrategy invitationAcceptedStrategy,
            @Qualifier("invitationRejectedStrategy") NotificationStrategy invitationRejectedStrategy,
            @Qualifier("scheduleChangeRequestStrategy") NotificationStrategy scheduleChangeRequestStrategy,
            @Qualifier("scheduleChangeApprovedStrategy") NotificationStrategy scheduleChangeApprovedStrategy,
            @Qualifier("scheduleChangeRejectedStrategy") NotificationStrategy scheduleChangeRejectedStrategy,
            @Qualifier("scheduleUpdatedDirectlyStrategy") NotificationStrategy scheduleUpdatedDirectlyStrategy,
            @Qualifier("roomScheduleAssignedStrategy") NotificationStrategy roomScheduleAssignedStrategy,
            @Qualifier("roomAssignmentAcceptedStrategy") NotificationStrategy roomAssignmentAcceptedStrategy,
            @Qualifier("roomAssignmentRejectedStrategy") NotificationStrategy roomAssignmentRejectedStrategy,
            @Qualifier("roomAssignmentChangeRequestedStrategy") NotificationStrategy roomAssignmentChangeRequestedStrategy,
            @Qualifier("roomAssignmentChangeApprovedStrategy") NotificationStrategy roomAssignmentChangeApprovedStrategy,
            @Qualifier("roomAssignmentChangeRejectedStrategy") NotificationStrategy roomAssignmentChangeRejectedStrategy,
            @Qualifier("familyTutorRequestStrategy") NotificationStrategy familyTutorRequestStrategy,
            @Qualifier("familyRequestAcceptedStrategy") NotificationStrategy familyRequestAcceptedStrategy,
            @Qualifier("familyRequestRejectedStrategy") NotificationStrategy familyRequestRejectedStrategy,
            @Qualifier("familyAccessRevokedStrategy") NotificationStrategy familyAccessRevokedStrategy,
            // ── Turnos: confirmación / cancelación ──────────────────────────────────
            @Qualifier("appointmentConfirmedStrategy") NotificationStrategy appointmentConfirmedStrategy,
            @Qualifier("appointmentCancelledStrategy") NotificationStrategy appointmentCancelledStrategy,
            // ── Muro de empresa ─────────────────────────────────────────────────────
            @Qualifier("companyUpdateStrategy") NotificationStrategy companyUpdateStrategy,
            // ── Recordatorios automáticos (Sprint 2 #4) ─────────────────────────────
            @Qualifier("professionalAppointmentReminderStrategy") NotificationStrategy professionalAppointmentReminderStrategy,
            @Qualifier("ownerDailySummaryStrategy") NotificationStrategy ownerDailySummaryStrategy,
            // ── Waitlist (Sprint 2 #15-16) ───────────────────────────────────────────
            @Qualifier("waitlistSlotAvailableStrategy") NotificationStrategy waitlistSlotAvailableStrategy,
            // ── Ausencia profesional (Sprint 3 #23, rediseño Sprint 4) ───────────────
            @Qualifier("professionalAbsenceStrategy") NotificationStrategy professionalAbsenceStrategy,
            @Qualifier("absenceRequestPendingStrategy") NotificationStrategy absenceRequestPendingStrategy,
            @Qualifier("absenceApprovedStrategy") NotificationStrategy absenceApprovedStrategy,
            @Qualifier("absenceRejectedStrategy") NotificationStrategy absenceRejectedStrategy,
            @Qualifier("absenceRegisteredByOwnerStrategy") NotificationStrategy absenceRegisteredByOwnerStrategy,
            @Qualifier("absenceAutoCancelledStrategy") NotificationStrategy absenceAutoCancelledStrategy,
            // ── Agenda + Sistema ──────────────────────────────────────────────────────
            @Qualifier("scheduleChangedStrategy") NotificationStrategy scheduleChangedStrategy,
            @Qualifier("systemMessageStrategy") NotificationStrategy systemMessageStrategy,
            // ── Chat (Sprint 4 #25 v2) ──────────────────────────────────────────────
            @Qualifier("chatNewMessageStrategy") NotificationStrategy chatNewMessageStrategy,
            // ── Membresía con créditos ─────────────────────────────────────────────
            @Qualifier("creditLowStrategy") NotificationStrategy creditLowStrategy,
            @Qualifier("creditExpiringStrategy") NotificationStrategy creditExpiringStrategy,
            @Qualifier("creditExpiredStrategy") NotificationStrategy creditExpiredStrategy,
            @Qualifier("creditRefundedStrategy") NotificationStrategy creditRefundedStrategy,
            // ── Clases fijas ──────────────────────────────────────────────────────
            @Qualifier("fixedClassEnrolledStrategy") NotificationStrategy fixedClassEnrolledStrategy,
            @Qualifier("fixedClassRenewalReminderStrategy") NotificationStrategy fixedClassRenewalReminderStrategy,
            @Qualifier("fixedClassRenewedStrategy") NotificationStrategy fixedClassRenewedStrategy,
            @Qualifier("fixedClassCancelledNonpaymentStrategy") NotificationStrategy fixedClassCancelledNonpaymentStrategy,
            @Qualifier("fixedClassSessionCancelledStrategy") NotificationStrategy fixedClassSessionCancelledStrategy,
            @Qualifier("personalEventReminderStrategy") NotificationStrategy personalEventReminderStrategy,
            // ── Amigos (Fase B) ─────────────────────────────────────────────────────
            @Qualifier("friendRequestReceivedStrategy") NotificationStrategy friendRequestReceivedStrategy,
            @Qualifier("friendRequestAcceptedStrategy") NotificationStrategy friendRequestAcceptedStrategy,
            // ── Coordinación horarios (Fase C) ───────────────────────────────────────
            @Qualifier("coordinationInviteStrategy") NotificationStrategy coordinationInviteStrategy,
            @Qualifier("coordinationProposalStrategy") NotificationStrategy coordinationProposalStrategy,
            @Qualifier("coordinationCounterStrategy") NotificationStrategy coordinationCounterStrategy,
            @Qualifier("coordinationConfirmedStrategy") NotificationStrategy coordinationConfirmedStrategy,
            @Qualifier("coordinationCancelledStrategy") NotificationStrategy coordinationCancelledStrategy,
            // ── Suplencia de profesional ───────────────────────────────────────────
            @Qualifier("professionalSubstitutedStrategy") NotificationStrategy professionalSubstitutedStrategy,
            // ── Nuevas reservas (profesional + owner) ─────────────────────────────
            @Qualifier("newAppointmentForProfessionalStrategy") NotificationStrategy newAppointmentForProfessionalStrategy,
            @Qualifier("newAppointmentForOwnerStrategy") NotificationStrategy newAppointmentForOwnerStrategy,
            // ── Pagos (MercadoPago) ────────────────────────────────────────────────
            @Qualifier("paymentConfirmedStrategy") NotificationStrategy paymentConfirmedStrategy,
            @Qualifier("paymentFailedStrategy") NotificationStrategy paymentFailedStrategy,
            // ── Reagendamiento ────────────────────────────────────────────────────
            @Qualifier("appointmentRescheduledStrategy") NotificationStrategy appointmentRescheduledStrategy,
            // ── Reviews ──────────────────────────────────────────────────────────
            @Qualifier("negativeReviewAlertStrategy") NotificationStrategy negativeReviewAlertStrategy
    ) {
        this.strategyMap = new HashMap<>();

        strategyMap.put(NotificationType.PROFESSIONAL_INVITATION,       professionalInvitationStrategy);
        strategyMap.put(NotificationType.APPOINTMENT_REMINDER,          appointmentReminderStrategy);
        strategyMap.put(NotificationType.INVITATION_ACCEPTED,           invitationAcceptedStrategy);
        strategyMap.put(NotificationType.INVITATION_REJECTED,           invitationRejectedStrategy);
        strategyMap.put(NotificationType.SCHEDULE_CHANGE_REQUEST,       scheduleChangeRequestStrategy);
        strategyMap.put(NotificationType.SCHEDULE_CHANGE_APPROVED,      scheduleChangeApprovedStrategy);
        strategyMap.put(NotificationType.SCHEDULE_CHANGE_REJECTED,      scheduleChangeRejectedStrategy);
        strategyMap.put(NotificationType.SCHEDULE_UPDATED_DIRECTLY,     scheduleUpdatedDirectlyStrategy);
        strategyMap.put(NotificationType.ROOM_SCHEDULE_ASSIGNED,        roomScheduleAssignedStrategy);
        strategyMap.put(NotificationType.ROOM_ASSIGNMENT_ACCEPTED,      roomAssignmentAcceptedStrategy);
        strategyMap.put(NotificationType.ROOM_ASSIGNMENT_REJECTED,      roomAssignmentRejectedStrategy);
        strategyMap.put(NotificationType.ROOM_ASSIGNMENT_CHANGE_REQUESTED,  roomAssignmentChangeRequestedStrategy);
        strategyMap.put(NotificationType.ROOM_ASSIGNMENT_CHANGE_APPROVED,   roomAssignmentChangeApprovedStrategy);
        strategyMap.put(NotificationType.ROOM_ASSIGNMENT_CHANGE_REJECTED,   roomAssignmentChangeRejectedStrategy);
        strategyMap.put(NotificationType.FAMILY_TUTOR_REQUEST,          familyTutorRequestStrategy);
        strategyMap.put(NotificationType.FAMILY_REQUEST_ACCEPTED,       familyRequestAcceptedStrategy);
        strategyMap.put(NotificationType.FAMILY_REQUEST_REJECTED,       familyRequestRejectedStrategy);
        strategyMap.put(NotificationType.FAMILY_ACCESS_REVOKED,         familyAccessRevokedStrategy);
        // ── nuevas ───────────────────────────────────────────────────────────────
        strategyMap.put(NotificationType.APPOINTMENT_CONFIRMED,             appointmentConfirmedStrategy);
        strategyMap.put(NotificationType.APPOINTMENT_CANCELLED,             appointmentCancelledStrategy);
        strategyMap.put(NotificationType.COMPANY_UPDATE,                    companyUpdateStrategy);
        strategyMap.put(NotificationType.PROFESSIONAL_APPOINTMENT_REMINDER, professionalAppointmentReminderStrategy);
        strategyMap.put(NotificationType.OWNER_DAILY_SUMMARY,               ownerDailySummaryStrategy);
        // ── Waitlist ─────────────────────────────────────────────────────────────
        strategyMap.put(NotificationType.WAITLIST_SLOT_AVAILABLE,           waitlistSlotAvailableStrategy);
        // ── Ausencia profesional ─────────────────────────────────────────────────
        strategyMap.put(NotificationType.PROFESSIONAL_ABSENCE,              professionalAbsenceStrategy);
        strategyMap.put(NotificationType.ABSENCE_REQUEST_PENDING,            absenceRequestPendingStrategy);
        strategyMap.put(NotificationType.ABSENCE_APPROVED,                  absenceApprovedStrategy);
        strategyMap.put(NotificationType.ABSENCE_REJECTED,                   absenceRejectedStrategy);
        strategyMap.put(NotificationType.ABSENCE_REGISTERED_BY_OWNER,        absenceRegisteredByOwnerStrategy);
        strategyMap.put(NotificationType.ABSENCE_AUTO_CANCELLED,             absenceAutoCancelledStrategy);
        // ── Agenda + Sistema ─────────────────────────────────────────────────────
        strategyMap.put(NotificationType.SCHEDULE_CHANGED,                  scheduleChangedStrategy);
        strategyMap.put(NotificationType.SYSTEM_MESSAGE,                    systemMessageStrategy);
        // ── Chat ──────────────────────────────────────────────────────────────────
        strategyMap.put(NotificationType.CHAT_NEW_MESSAGE,                  chatNewMessageStrategy);
        // ── Membresía con créditos ─────────────────────────────────────────────────
        strategyMap.put(NotificationType.CREDIT_LOW,                       creditLowStrategy);
        strategyMap.put(NotificationType.CREDIT_EXPIRING,                   creditExpiringStrategy);
        strategyMap.put(NotificationType.CREDIT_EXPIRED,                    creditExpiredStrategy);
        strategyMap.put(NotificationType.CREDIT_REFUNDED,                   creditRefundedStrategy);
        // ── Clases fijas ───────────────────────────────────────────────────────────
        strategyMap.put(NotificationType.FIXED_CLASS_ENROLLED,              fixedClassEnrolledStrategy);
        strategyMap.put(NotificationType.FIXED_CLASS_RENEWAL_REMINDER,      fixedClassRenewalReminderStrategy);
        strategyMap.put(NotificationType.FIXED_CLASS_RENEWED,                fixedClassRenewedStrategy);
        strategyMap.put(NotificationType.FIXED_CLASS_CANCELLED_NONPAYMENT,   fixedClassCancelledNonpaymentStrategy);
        strategyMap.put(NotificationType.FIXED_CLASS_SESSION_CANCELLED,     fixedClassSessionCancelledStrategy);
        strategyMap.put(NotificationType.PERSONAL_EVENT_REMINDER,           personalEventReminderStrategy);
        // ── Amigos (Fase B) ─────────────────────────────────────────────────────────
        strategyMap.put(NotificationType.FRIEND_REQUEST_RECEIVED,           friendRequestReceivedStrategy);
        strategyMap.put(NotificationType.FRIEND_REQUEST_ACCEPTED,           friendRequestAcceptedStrategy);
        strategyMap.put(NotificationType.COORDINATION_INVITE,                 coordinationInviteStrategy);
        strategyMap.put(NotificationType.COORDINATION_PROPOSAL,             coordinationProposalStrategy);
        strategyMap.put(NotificationType.COORDINATION_COUNTER,              coordinationCounterStrategy);
        strategyMap.put(NotificationType.COORDINATION_CONFIRMED,            coordinationConfirmedStrategy);
        strategyMap.put(NotificationType.COORDINATION_CANCELLED,              coordinationCancelledStrategy);
        // ── Suplencia de profesional ─────────────────────────────────────────────
        strategyMap.put(NotificationType.PROFESSIONAL_SUBSTITUTED,          professionalSubstitutedStrategy);
        // ── Nuevas reservas ───────────────────────────────────────────────────────
        strategyMap.put(NotificationType.NEW_APPOINTMENT_FOR_PROFESSIONAL,  newAppointmentForProfessionalStrategy);
        strategyMap.put(NotificationType.NEW_APPOINTMENT_FOR_OWNER,         newAppointmentForOwnerStrategy);
        // ── Pagos ──────────────────────────────────────────────────────────────────
        strategyMap.put(NotificationType.PAYMENT_CONFIRMED,                 paymentConfirmedStrategy);
        strategyMap.put(NotificationType.PAYMENT_FAILED,                    paymentFailedStrategy);
        // ── Reagendamiento ────────────────────────────────────────────────────────
        strategyMap.put(NotificationType.APPOINTMENT_RESCHEDULED,           appointmentRescheduledStrategy);
        // ── Reviews ───────────────────────────────────────────────────────────
        strategyMap.put(NotificationType.NEGATIVE_REVIEW_ALERT,             negativeReviewAlertStrategy);

        log.info("NotificationFactory initialized with {} strategies", strategyMap.size());
    }

    /**
     * Obtiene la estrategia apropiada para un tipo de notificación.
     * 
     * @param type Tipo de notificación
     * @return Estrategia correspondiente
     * @throws IllegalArgumentException si no existe estrategia para el tipo
     */
    public NotificationStrategy getStrategy(NotificationType type) {
        NotificationStrategy strategy = strategyMap.get(type);
        
        if (strategy == null) {
            log.error("No strategy found for notification type: {}", type);
            throw new IllegalArgumentException("No strategy implemented for notification type: " + type);
        }
        
        return strategy;
    }

    /**
     * Verifica si existe una estrategia para un tipo de notificación.
     * 
     * @param type Tipo de notificación
     * @return true si existe estrategia, false en caso contrario
     */
    public boolean hasStrategy(NotificationType type) {
        return strategyMap.containsKey(type);
    }

    /**
     * Registra una nueva estrategia dinámicamente (uso avanzado).
     * Útil para plugins o extensiones en runtime.
     * 
     * @param type Tipo de notificación
     * @param strategy Implementación de la estrategia
     */
    public void registerStrategy(NotificationType type, NotificationStrategy strategy) {
        if (strategyMap.containsKey(type)) {
            log.warn("Overwriting existing strategy for type: {}", type);
        }
        
        strategyMap.put(type, strategy);
        log.info("Registered strategy for notification type: {}", type);
    }
}
