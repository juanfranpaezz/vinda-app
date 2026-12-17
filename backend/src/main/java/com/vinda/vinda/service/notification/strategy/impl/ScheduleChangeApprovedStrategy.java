package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de cambio de horario aprobado.
 * Notifica al owner que el profesional aprobó el cambio.
 */
@Slf4j
@Component("scheduleChangeApprovedStrategy")
public class ScheduleChangeApprovedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing SCHEDULE_CHANGE_APPROVED notification for owner {}", 
                 PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalName = (String) data.get("professionalName");
        String companyName = (String) data.get("companyName");
        String responseMessage = (String) data.get("responseMessage");
        
        if (professionalName == null || companyName == null) {
            return "Un profesional ha aprobado tu solicitud de cambio de horarios.";
        }
        
        String message = String.format("%s ha aprobado tu solicitud de cambio de horarios para %s.", 
                                      professionalName, companyName);
        
        if (responseMessage != null && !responseMessage.isEmpty()) {
            message += " Mensaje: \"" + responseMessage + "\"";
        }
        
        return message;
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object companyId = data.get("companyId");
        Object professionalId = data.get("professionalId");
        
        if (companyId != null && professionalId != null) {
            return "/dashboard/professionals/" + professionalId;
        }
        return "/dashboard/professionals";
    }

    @Override
    public boolean requiresAction() {
        return false; // Es informativa
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String professionalName = (String) data.get("professionalName");
        if (professionalName != null) {
            return professionalName + " aprobó cambio de horarios";
        }
        return "Cambio de horarios aprobado";
    }

    @Override
    public Integer getExpirationDays() {
        return null; // No expira
    }
}

