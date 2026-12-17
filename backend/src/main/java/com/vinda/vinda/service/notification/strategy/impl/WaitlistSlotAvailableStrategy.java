package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de turno disponible en lista de espera.
 *
 * Datos esperados en el mapa:
 * - waitlistId       : Long
 * - appointmentId    : Long
 * - serviceName      : String
 * - professionalName : String
 * - appointmentDate  : String  (dd/MM/yyyy)
 * - startTime        : String  (HH:mm)
 * - waitlistType     : String  ("NEW_SLOT" | "CANCELLATION")
 * - expiresAt        : String  (HH:mm — hora límite para aceptar)
 */
@Slf4j
@Component("waitlistSlotAvailableStrategy")
public class WaitlistSlotAvailableStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing WAITLIST_SLOT_AVAILABLE for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String serviceName      = safeString(data.get("serviceName"), "el servicio");
        String professionalName = safeString(data.get("professionalName"), "tu profesional");
        String date             = safeString(data.get("appointmentDate"), "");
        String time             = safeString(data.get("startTime"), "");
        String expiresAt        = safeString(data.get("expiresAt"), "");

        String expiry = expiresAt.isBlank() ? "" : String.format(" Tenés 24 horas para aceptar (hasta las %s).", expiresAt);

        return String.format(
                "¡Se liberó un turno de %s con %s para el %s a las %s!%s",
                serviceName, professionalName, date, time, expiry);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/waitlists";
    }

    @Override
    public boolean requiresAction() {
        return true;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "🎉 ¡Turno disponible para vos!";
    }

    @Override
    public Integer getExpirationDays() {
        return 1;
    }

    private static String safeString(Object value, String fallback) {
        return (value == null || "null".equals(String.valueOf(value))) ? fallback : String.valueOf(value);
    }
}
