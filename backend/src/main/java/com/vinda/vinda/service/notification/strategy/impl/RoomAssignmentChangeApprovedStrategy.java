package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificar al profesional que su solicitud fue aprobada.
 * 
 * Datos esperados:
 * - changeRequestId: ID de la solicitud (Long)
 * - roomName: Nombre de la sala (String)
 * - branchName: Nombre de la sucursal (String) - opcional
 * - responseReason: Razón de aprobación del owner (String) - opcional
 * - appliedChange: Descripción del cambio aplicado (String)
 * 
 * Solo informativa para profesional.
 */
@Slf4j
@Component("roomAssignmentChangeApprovedStrategy")
public class RoomAssignmentChangeApprovedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing ROOM_ASSIGNMENT_CHANGE_APPROVED notification for user {}", 
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String roomName = (String) data.get("roomName");
        String branchName = (String) data.get("branchName");
        String responseReason = (String) data.get("responseReason");
        String appliedChange = (String) data.get("appliedChange");

        StringBuilder message = new StringBuilder();
        message.append("Tu solicitud de cambio para ");
        
        if (roomName != null) {
            message.append(roomName);
            if (branchName != null) {
                message.append(", ").append(branchName);
            }
        } else {
            message.append("la sala");
        }
        
        message.append(" ha sido aprobada.");

        if (appliedChange != null && !appliedChange.isBlank()) {
            message.append(" Cambio aplicado: ").append(appliedChange).append(".");
        }

        if (responseReason != null && !responseReason.isBlank()) {
            message.append(" Nota: ").append(responseReason);
        }

        return message.toString();
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Solicitud de cambio aprobada";
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/professional/calendar"; // Redirige a su calendario
    }

    @Override
    public boolean requiresAction() {
        return false; // Solo informativa
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}

