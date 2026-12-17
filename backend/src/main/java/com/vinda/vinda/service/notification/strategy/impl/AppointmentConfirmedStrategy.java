package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de turno confirmado.
 *
 * Datos esperados en el mapa:
 * - appointmentId    : Long
 * - professionalName : String
 * - serviceName      : String (opcional)
 * - appointmentDate  : String  (dd/MM/yyyy)
 * - startTime        : String  (HH:mm)
 */
@Slf4j
@Component("appointmentConfirmedStrategy")
public class AppointmentConfirmedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing APPOINTMENT_CONFIRMED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalName = String.valueOf(data.getOrDefault("professionalName", "el profesional"));
        String serviceName      = (String) data.get("serviceName");
        String date             = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time             = String.valueOf(data.getOrDefault("startTime", ""));

        String serviceText = (serviceName != null && !serviceName.isBlank())
                ? " para " + serviceName : "";

        return String.format(
                "Tu turno%s con %s el %s a las %s fue confirmado. ¡Te esperamos!",
                serviceText, professionalName, date, time);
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
        return "✅ Turno confirmado";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
