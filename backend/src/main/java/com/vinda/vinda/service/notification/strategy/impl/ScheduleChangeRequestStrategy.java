package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de solicitud de cambio de horario.
 * El owner solicita cambiar horarios del profesional, requiere aprobación.
 */
@Slf4j
@Component("scheduleChangeRequestStrategy")
public class ScheduleChangeRequestStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing SCHEDULE_CHANGE_REQUEST notification for professional {}", 
                 PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
        // Lógica adicional si fuera necesaria (ej: enviar email)
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String companyName = (String) data.get("companyName");
        String requesterName = (String) data.get("requesterName");
        Object changesCount = data.get("changesCount");
        
        if (companyName == null) {
            return "Tienes una nueva solicitud de cambio de horarios.";
        }
        
        String changesText = changesCount != null ? changesCount + " cambio(s)" : "cambios";
        return String.format("%s de %s solicita modificar tus horarios (%s). Por favor revisa y aprueba o rechaza la solicitud.", 
                           requesterName != null ? requesterName : "Un administrador",
                           companyName,
                           changesText);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object requestId = data.get("requestId");
        if (requestId != null) {
            return "/professional/schedule-requests/" + requestId;
        }
        return "/professional/schedule-requests";
    }

    @Override
    public boolean requiresAction() {
        return true; // Requiere que el profesional apruebe o rechace
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String companyName = (String) data.get("companyName");
        if (companyName != null) {
            return "Solicitud de cambio de horarios - " + companyName;
        }
        return "Nueva solicitud de cambio de horarios";
    }

    @Override
    public Integer getExpirationDays() {
        return 7; // Expira en 7 días
    }
}

