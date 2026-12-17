package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para recordatorios de turno dirigidos al PROFESIONAL.
 *
 * Datos esperados en el mapa:
 * - appointmentId    : Long
 * - clientName       : String
 * - serviceName      : String (opcional)
 * - appointmentDate  : String  (dd/MM/yyyy)
 * - startTime        : String  (HH:mm)
 * - hoursBefore      : Integer
 * - branchName       : String
 * - isVirtual        : Boolean
 */
@Slf4j
@Component("professionalAppointmentReminderStrategy")
public class ProfessionalAppointmentReminderStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing PROFESSIONAL_APPOINTMENT_REMINDER for professional {}",
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String clientName   = String.valueOf(data.getOrDefault("clientName", "un cliente"));
        String serviceName  = (String) data.get("serviceName");
        String date         = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time         = String.valueOf(data.getOrDefault("startTime", ""));
        Boolean isVirtual   = Boolean.TRUE.equals(data.get("isVirtual"));
        String branchName   = (String) data.get("branchName");
        Integer hoursBefore = data.get("hoursBefore") instanceof Number n ? n.intValue() : null;

        String serviceText = (serviceName != null && !serviceName.isBlank())
                ? " · " + serviceName : "";
        String locationText = isVirtual ? "📹 Virtual"
                : (branchName != null ? "📍 " + branchName : "");
        String timeText = hoursBefore != null && hoursBefore <= 1
                ? "en " + hoursBefore + " hora"
                : (hoursBefore != null ? "en " + hoursBefore + " horas" : "pronto");

        return String.format(
                "Tenés un turno %s con %s%s · %s %s · %s",
                timeText, clientName, serviceText, date, time, locationText);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/dashboard/clients";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        Integer hoursBefore = data.get("hoursBefore") instanceof Number n ? n.intValue() : null;
        if (hoursBefore != null && hoursBefore <= 1) {
            return "🗓️ Turno en 1 hora";
        }
        return hoursBefore != null
                ? "🗓️ Turno en " + hoursBefore + " horas"
                : "🗓️ Recordatorio de turno";
    }

    @Override
    public Integer getExpirationDays() {
        return 1;
    }
}
