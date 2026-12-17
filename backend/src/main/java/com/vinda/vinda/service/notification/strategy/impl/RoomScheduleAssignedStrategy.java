package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de asignación a sala.
 * 
 * Datos esperados en 'data':
 * - assignmentId: ID de la asignación (Long)
 * - roomId: ID de la sala (Long)
 * - roomName: Nombre de la sala (String)
 * - branchName: Nombre de la sucursal (String)
 * - companyName: Nombre de la empresa (String)
 * - weekdayName: Día de la semana (String, ej: "Lunes") - nullable
 * - startTime: Hora inicio (String, ej: "09:00") - nullable
 * - endTime: Hora fin (String, ej: "18:00") - nullable
 * - assignedByName: Nombre del owner que asignó (String)
 * 
 * REQUIERE ACCIÓN: Profesional debe aceptar/rechazar.
 */
@Slf4j
@Component("roomScheduleAssignedStrategy")
public class RoomScheduleAssignedStrategy implements NotificationStrategy {

    private static final int EXPIRATION_DAYS = 7; // 7 días para aceptar/rechazar

    @Override
    public void process(Notification notification) {
        if (notification.getData() == null || notification.getData().isEmpty()) {
            log.error("RoomScheduleAssigned notification {} missing data", notification.getId());
            throw new IllegalStateException("Notification data is required for ROOM_SCHEDULE_ASSIGNED type");
        }

        log.info("Processing ROOM_SCHEDULE_ASSIGNED notification for user {}", 
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String roomName = (String) data.get("roomName");
        String branchName = (String) data.get("branchName");
        String companyName = (String) data.get("companyName");
        String assignedByName = (String) data.get("assignedByName");
        String weekdayName = (String) data.get("weekdayName");
        String startTime = (String) data.get("startTime");
        String endTime = (String) data.get("endTime");

        StringBuilder message = new StringBuilder();
        message.append(assignedByName != null ? assignedByName : "El administrador")
               .append(" te ha asignado para trabajar en ")
               .append(roomName != null ? roomName : "una sala");
        
        if (branchName != null) {
            message.append(", ").append(branchName);
        }
        
        if (companyName != null) {
            message.append(" (").append(companyName).append(")");
        }
        
        message.append(".");

        // Detalles de horario si están presentes
        if (weekdayName != null || startTime != null) {
            message.append(" Horarios: ");
            if (weekdayName != null) {
                message.append(weekdayName).append(" ");
            }
            if (startTime != null && endTime != null) {
                message.append("de ").append(startTime).append(" a ").append(endTime);
            }
            message.append(".");
        } else {
            message.append(" Aplicable a todos los horarios de la sala.");
        }
        
        message.append(" Revisa los detalles y acepta o rechaza la asignación.");

        return message.toString();
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String roomName = (String) data.get("roomName");
        return "Nueva asignación: " + (roomName != null ? roomName : "Sala");
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object assignmentId = data.get("assignmentId");
        if (assignmentId == null) {
            log.warn("Missing assignmentId in notification data");
            return "/professional/room-assignments";
        }
        return "/professional/room-assignments/" + assignmentId;
    }

    @Override
    public boolean requiresAction() {
        return true; // ✅ CRÍTICO: Requiere aceptación del profesional
    }

    @Override
    public Integer getExpirationDays() {
        return EXPIRATION_DAYS;
    }
}

