package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Notificación al owner/supervisor: un profesional solicitó una ausencia.
 * Datos: professionalName, startDate, endDate, absenceId.
 */
@Slf4j
@Component("absenceRequestPendingStrategy")
public class AbsenceRequestPendingStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("[AbsenceRequestPending] Notificación {} para usuario {}",
                notification.getId(), PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String name = String.valueOf(data.getOrDefault("professionalName", "Un profesional"));
        return "Solicitud de ausencia de " + name;
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String name = String.valueOf(data.getOrDefault("professionalName", "Un profesional"));
        String start = String.valueOf(data.getOrDefault("startDate", ""));
        String end = String.valueOf(data.getOrDefault("endDate", ""));
        return String.format("%s solicitó una ausencia del %s al %s. Revisá las solicitudes pendientes para aprobar o rechazar.", name, start, end);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/owner/company-settings?tab=absences";
    }

    @Override
    public boolean requiresAction() {
        return true;
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
