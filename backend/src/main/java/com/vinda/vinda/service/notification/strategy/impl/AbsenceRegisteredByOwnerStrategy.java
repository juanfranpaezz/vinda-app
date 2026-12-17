package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Notificación al profesional: se registró una ausencia en su nombre (por owner/supervisor).
 * Datos: startDate, endDate.
 */
@Slf4j
@Component("absenceRegisteredByOwnerStrategy")
public class AbsenceRegisteredByOwnerStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("[AbsenceRegisteredByOwner] Notificación {} para usuario {}",
                notification.getId(), PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Ausencia registrada en tu nombre";
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String start = String.valueOf(data.getOrDefault("startDate", ""));
        String end = String.valueOf(data.getOrDefault("endDate", ""));
        return String.format("Se registró una ausencia en tu nombre del %s al %s. Los clientes con turnos afectados fueron notificados.", start, end);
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
