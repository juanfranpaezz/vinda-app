package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Notificación al profesional: su solicitud de ausencia fue aprobada.
 * Datos: startDate, endDate.
 */
@Slf4j
@Component("absenceApprovedStrategy")
public class AbsenceApprovedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("[AbsenceApproved] Notificación {} para usuario {}",
                notification.getId(), PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Ausencia aprobada";
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String start = String.valueOf(data.getOrDefault("startDate", ""));
        String end = String.valueOf(data.getOrDefault("endDate", ""));
        return String.format("Tu ausencia del %s al %s fue aprobada. Los clientes con turnos afectados fueron notificados.", start, end);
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
