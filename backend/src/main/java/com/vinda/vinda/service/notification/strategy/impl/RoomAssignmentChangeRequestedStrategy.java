package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificar al owner de una solicitud de cambio.
 * 
 * Datos esperados:
 * - changeRequestId: ID de la solicitud (Long)
 * - professionalName: Nombre del profesional (String)
 * - changeType: Tipo de cambio (String: CANCEL, MODIFY_TIME, REMOVE_DAY)
 * - roomName: Nombre de la sala (String)
 * - branchName: Nombre de la sucursal (String) - opcional
 * - requestReason: Razón de la solicitud (String)
 * - proposedTime: Horario propuesto (String) - si es MODIFY_TIME
 * 
 * REQUIERE ACCIÓN: Owner debe aprobar/rechazar.
 */
@Slf4j
@Component("roomAssignmentChangeRequestedStrategy")
public class RoomAssignmentChangeRequestedStrategy implements NotificationStrategy {

    private static final int EXPIRATION_DAYS = 14; // 14 días para revisar

    @Override
    public void process(Notification notification) {
        if (notification.getData() == null || notification.getData().isEmpty()) {
            log.error("RoomAssignmentChangeRequested notification {} missing data", notification.getId());
            throw new IllegalStateException("Notification data required for ROOM_ASSIGNMENT_CHANGE_REQUESTED");
        }

        log.info("Processing ROOM_ASSIGNMENT_CHANGE_REQUESTED notification for user {}", 
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalName = (String) data.get("professionalName");
        String changeType = (String) data.get("changeType");
        String roomName = (String) data.get("roomName");
        String branchName = (String) data.get("branchName");
        String requestReason = (String) data.get("requestReason");
        String proposedTime = (String) data.get("proposedTime");

        StringBuilder message = new StringBuilder();
        message.append(professionalName != null ? professionalName : "Un profesional")
               .append(" ha solicitado ");

        // Describir tipo de cambio
        String changeDescription = switch (changeType != null ? changeType : "") {
            case "CANCEL" -> "cancelar su asignación";
            case "MODIFY_TIME" -> "modificar el horario";
            case "REMOVE_DAY" -> "remover un día específico";
            default -> "un cambio";
        };
        
        message.append(changeDescription)
               .append(" en ")
               .append(roomName != null ? roomName : "la sala");
        
        if (branchName != null) {
            message.append(", ").append(branchName);
        }
        
        message.append(".");

        if (proposedTime != null && !proposedTime.isBlank()) {
            message.append(" Horario propuesto: ").append(proposedTime).append(".");
        }

        if (requestReason != null && !requestReason.isBlank()) {
            message.append(" Motivo: ").append(requestReason);
        }

        message.append(" Revisa y aprueba o rechaza la solicitud.");

        return message.toString();
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String professionalName = (String) data.get("professionalName");
        return "Solicitud de cambio de " + (professionalName != null ? professionalName : "profesional");
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object changeRequestId = data.get("changeRequestId");
        if (changeRequestId == null) {
            log.warn("Missing changeRequestId in notification data");
            return "/owner/change-requests";
        }
        return "/owner/change-requests/" + changeRequestId;
    }

    @Override
    public boolean requiresAction() {
        return true; // ✅ REQUIERE ACCIÓN: Owner debe revisar
    }

    @Override
    public Integer getExpirationDays() {
        return EXPIRATION_DAYS;
    }
}

