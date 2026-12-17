package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificar al owner que el profesional rechazó la asignación.
 * 
 * Datos esperados:
 * - assignmentId: ID de la asignación (Long)
 * - professionalName: Nombre del profesional (String)
 * - roomName: Nombre de la sala (String)
 * - branchName: Nombre de la sucursal (String) - opcional
 * - rejectionReason: Razón del rechazo (String) - opcional
 * 
 * Solo informativa para owner.
 */
@Slf4j
@Component("roomAssignmentRejectedStrategy")
public class RoomAssignmentRejectedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing ROOM_ASSIGNMENT_REJECTED notification for user {}", 
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalName = (String) data.get("professionalName");
        String roomName = (String) data.get("roomName");
        String branchName = (String) data.get("branchName");
        String rejectionReason = (String) data.get("rejectionReason");

        StringBuilder message = new StringBuilder();
        message.append(professionalName != null ? professionalName : "El profesional")
               .append(" ha rechazado la asignación en ")
               .append(roomName != null ? roomName : "la sala");
        
        if (branchName != null) {
            message.append(", ").append(branchName);
        }
        
        message.append(".");

        if (rejectionReason != null && !rejectionReason.isBlank()) {
            message.append(" Motivo: ").append(rejectionReason);
        }

        return message.toString();
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String professionalName = (String) data.get("professionalName");
        return "Asignación rechazada por " + (professionalName != null ? professionalName : "profesional");
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object assignmentId = data.get("assignmentId");
        if (assignmentId != null) {
            return "/owner/room-assignments/" + assignmentId;
        }
        return "/owner/rooms";
    }

    @Override
    public boolean requiresAction() {
        return false; // Solo informativa
    }

    @Override
    public Integer getExpirationDays() {
        return 7; // Se archiva en 7 días
    }
}

