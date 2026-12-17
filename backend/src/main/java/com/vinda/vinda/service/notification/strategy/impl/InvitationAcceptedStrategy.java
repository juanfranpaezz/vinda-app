package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de invitación aceptada.
 * 
 * Notifica al owner cuando un professional acepta la invitación.
 * 
 * Datos esperados:
 * - professionalEmail: Email del professional (String)
 * - professionalName: Nombre del professional (String)
 * - companyName: Nombre de la empresa (String)
 * - companyId: ID de la empresa (Long)
 */
@Slf4j
@Component("invitationAcceptedStrategy")
public class InvitationAcceptedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing INVITATION_ACCEPTED notification for owner {}", 
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalEmail = (String) data.get("professionalEmail");
        String professionalName = (String) data.get("professionalName");
        String companyName = (String) data.get("companyName");

        if (professionalName != null && !professionalName.equals(professionalEmail)) {
            return String.format(
                "%s (%s) ha aceptado tu invitación y ahora es parte de %s.",
                professionalName,
                professionalEmail,
                companyName
            );
        }

        return String.format(
            "%s ha aceptado tu invitación y ahora es parte de %s.",
            professionalEmail,
            companyName
        );
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        // Redirigir a la lista de profesionales
        return "/dashboard/professionals";
    }

    @Override
    public boolean requiresAction() {
        return false; // Solo informativa
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Invitación aceptada ✅";
    }

    @Override
    public Integer getExpirationDays() {
        return 30; // Expira en 30 días (informativa)
    }
}

