package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de turno cancelado.
 *
 * Datos esperados en el mapa:
 * - appointmentId    : Long
 * - professionalName : String
 * - serviceName      : String (opcional)
 * - appointmentDate  : String  (dd/MM/yyyy)
 * - startTime        : String  (HH:mm)
 * - cancelledBy      : String  ("CLIENT" | "PROFESSIONAL" | "OWNER" | "SYSTEM")
 */
@Slf4j
@Component("appointmentCancelledStrategy")
public class AppointmentCancelledStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing APPOINTMENT_CANCELLED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalName = String.valueOf(data.getOrDefault("professionalName", "el profesional"));
        String date             = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time             = String.valueOf(data.getOrDefault("startTime", ""));
        String cancelledBy      = String.valueOf(data.getOrDefault("cancelledBy", ""));

        String suffix = "PROFESSIONAL".equals(cancelledBy) || "OWNER".equals(cancelledBy)
                ? " Contactate con la empresa si tenés dudas."
                : "";

        return String.format(
                "Tu turno con %s el %s a las %s fue cancelado.%s",
                professionalName, date, time, suffix);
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
        return "❌ Turno cancelado";
    }

    @Override
    public Integer getExpirationDays() {
        return 3;
    }
}
