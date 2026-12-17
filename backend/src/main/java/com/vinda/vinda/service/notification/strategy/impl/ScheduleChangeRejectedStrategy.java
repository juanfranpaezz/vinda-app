package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de cambio de horario rechazado.
 * Notifica al owner que el profesional rechazó el cambio.
 */
@Slf4j
@Component("scheduleChangeRejectedStrategy")
public class ScheduleChangeRejectedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing SCHEDULE_CHANGE_REJECTED notification for owner {}", 
                 PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalName = (String) data.get("professionalName");
        String companyName = (String) data.get("companyName");
        String responseMessage = (String) data.get("responseMessage");
        
        if (professionalName == null || companyName == null) {
            return "Un profesional ha rechazado tu solicitud de cambio de horarios.";
        }
        
        String message = String.format("%s ha rechazado tu solicitud de cambio de horarios para %s.", 
                                      professionalName, companyName);
        
        if (responseMessage != null && !responseMessage.isEmpty()) {
            message += " Motivo: \"" + responseMessage + "\"";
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
            return professionalName + " rechazó cambio de horarios";
        }
        return "Cambio de horarios rechazado";
    }

    @Override
    public Integer getExpirationDays() {
        return null; // No expira
    }
}

