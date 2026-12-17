package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de horarios actualizados directamente.
 * Notifica al profesional que el owner actualizó sus horarios (sin necesidad de aprobación).
 */
@Slf4j
@Component("scheduleUpdatedDirectlyStrategy")
public class ScheduleUpdatedDirectlyStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing SCHEDULE_UPDATED_DIRECTLY notification for professional {}", 
                 PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String companyName = (String) data.get("companyName");
        Object changesCount = data.get("changesCount");
        
        if (companyName == null) {
            return "Tus horarios han sido actualizados.";
        }
        
        String changesText = changesCount != null ? changesCount + " cambio(s)" : "cambios";
        return String.format("%s ha actualizado tus horarios (%s). Puedes revisarlos en tu panel de disponibilidad.", 
                           companyName, changesText);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        // TODO: Implementar ruta /professional/availability cuando se complete el sistema de subheaders
        // Por ahora retornamos null para evitar redirección a login
        return null;
    }

    @Override
    public boolean requiresAction() {
        return false; // Es informativa
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String companyName = (String) data.get("companyName");
        if (companyName != null) {
            return "Horarios actualizados - " + companyName;
        }
        return "Tus horarios fueron actualizados";
    }

    @Override
    public Integer getExpirationDays() {
        return null; // No expira
    }
}

