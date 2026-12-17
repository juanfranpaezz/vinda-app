package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para recordatorios de turno dirigidos al CLIENTE.
 *
 * Datos esperados en el mapa:
 * - appointmentId    : Long
 * - professionalName : String
 * - serviceName      : String  (opcional)
 * - appointmentDate  : String  (dd/MM/yyyy)
 * - startTime        : String  (HH:mm)
 * - hoursBefore      : Integer (ej: 24, 1)
 * - branchName       : String  (opcional)
 * - isVirtual        : Boolean (opcional, default false)
 * - forFamilyMember  : String  (nombre del familiar, null si es para el propio usuario)
 */
@Slf4j
@Component("appointmentReminderStrategy")
public class AppointmentReminderStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing APPOINTMENT_REMINDER for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalName = String.valueOf(data.getOrDefault("professionalName", "el profesional"));
        String serviceName      = (String) data.get("serviceName");
        String date             = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time             = String.valueOf(data.getOrDefault("startTime", ""));
        Boolean isVirtual       = Boolean.TRUE.equals(data.get("isVirtual"));
        String branchName       = (String) data.get("branchName");
        String familyMember     = (String) data.get("forFamilyMember");
        Integer hoursBefore     = data.get("hoursBefore") instanceof Number n ? n.intValue() : null;

        String forText = (familyMember != null && !familyMember.isBlank())
                ? " para " + familyMember : "";
        String serviceText = (serviceName != null && !serviceName.isBlank())
                ? " de " + serviceName : "";
        String locationText = isVirtual ? "📹 virtual"
                : (branchName != null && !branchName.isBlank() ? "📍 " + branchName : "");
        String timeText = hoursBefore != null && hoursBefore == 1
                ? "en 1 hora"
                : (hoursBefore != null && hoursBefore < 24 ? "en " + hoursBefore + " horas" : "mañana");

        String base = String.format(
                "Recordatorio: tu turno%s%s con %s es %s a las %s",
                forText, serviceText, professionalName, timeText, time);

        return locationText.isBlank() ? base + "." : base + " · " + locationText + ".";
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object id = data.get("appointmentId");
        return id != null ? "/client/appointments/" + id : "/client/appointments";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        Integer hoursBefore = data.get("hoursBefore") instanceof Number n ? n.intValue() : null;
        if (hoursBefore == null) return "🔔 Recordatorio de turno";
        if (hoursBefore >= 48) return "🔔 Recordatorio: turno en " + (hoursBefore / 24) + " días";
        if (hoursBefore >= 24) return "🔔 Recordatorio: turno mañana";
        if (hoursBefore == 1)  return "🔔 Turno en 1 hora";
        return "🔔 Turno en " + hoursBefore + " horas";
    }

    @Override
    public Integer getExpirationDays() {
        // Se usa null aquí porque la expiración real (appointment datetime + buffer)
        // la calcula NotificationReminderService antes de llamar createAndSendNotification.
        return null;
    }
}
