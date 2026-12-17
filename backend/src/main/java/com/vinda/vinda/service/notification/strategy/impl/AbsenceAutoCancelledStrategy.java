package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Notificación al cliente: su turno fue cancelado automáticamente por timeout de ausencia.
 * Informativa; no se aplicó penalidad.
 * Datos: professionalName, serviceName, appointmentDate, startTime.
 */
@Slf4j
@Component("absenceAutoCancelledStrategy")
public class AbsenceAutoCancelledStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("[AbsenceAutoCancelled] Notificación {} para usuario {}",
                notification.getId(), PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Turno cancelado automáticamente";
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String prof = String.valueOf(data.getOrDefault("professionalName", "el profesional"));
        String service = String.valueOf(data.getOrDefault("serviceName", "el servicio"));
        String date = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time = String.valueOf(data.getOrDefault("startTime", ""));
        return String.format(
                "Tu turno de %s del %s a las %s fue cancelado automáticamente porque %s no estará disponible. No se aplicó ninguna penalidad.",
                service, date, time, prof);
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
    public Integer getExpirationDays() {
        return 7;
    }
}
