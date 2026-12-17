package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Notificación al profesional: su solicitud de ausencia fue rechazada.
 * Datos: rejectionReason, startDate, endDate.
 */
@Slf4j
@Component("absenceRejectedStrategy")
public class AbsenceRejectedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("[AbsenceRejected] Notificación {} para usuario {}",
                notification.getId(), PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Solicitud de ausencia rechazada";
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String reason = String.valueOf(data.getOrDefault("rejectionReason", "")).trim();
        if (reason.isEmpty()) {
            return "Tu solicitud de ausencia fue rechazada.";
        }
        return String.format("Tu solicitud de ausencia fue rechazada. Motivo: %s", reason);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/professional/schedule";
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
