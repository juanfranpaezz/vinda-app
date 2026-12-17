package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de turno reagendado.
 *
 * Datos esperados en el mapa:
 * - appointmentId    : Long
 * - professionalName : String
 * - serviceName      : String (opcional)
 * - appointmentDate  : String  (dd/MM/yyyy)  — nueva fecha
 * - startTime        : String  (HH:mm)        — nueva hora
 * - oldDate          : String  (dd/MM/yyyy)  — fecha anterior (opcional)
 * - oldTime          : String  (HH:mm)        — hora anterior  (opcional)
 * - rescheduledBy    : String  ("CLIENT" | "PROFESSIONAL" | "OWNER") (opcional)
 */
@Slf4j
@Component("appointmentRescheduledStrategy")
public class AppointmentRescheduledStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing APPOINTMENT_RESCHEDULED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalName = String.valueOf(data.getOrDefault("professionalName", "el profesional"));
        String newDate          = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String newTime          = String.valueOf(data.getOrDefault("startTime", ""));
        String oldDate          = data.containsKey("oldDate") ? String.valueOf(data.get("oldDate")) : null;
        String oldTime          = data.containsKey("oldTime") ? String.valueOf(data.get("oldTime")) : null;

        if (oldDate != null && !oldDate.isBlank() && oldTime != null && !oldTime.isBlank()) {
            return String.format(
                    "Tu turno con %s fue reagendado. Antes: %s a las %s. Ahora: %s a las %s.",
                    professionalName, oldDate, oldTime, newDate, newTime);
        }
        return String.format(
                "Tu turno con %s fue reagendado para el %s a las %s.",
                professionalName, newDate, newTime);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/appointments";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Turno reagendado";
    }

    @Override
    public Integer getExpirationDays() {
        return 3;
    }
}
