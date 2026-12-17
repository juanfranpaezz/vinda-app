package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de invitación a ser profesional en una empresa.
 * 
 * Datos esperados en el mapa 'data':
 * - invitationId: ID de la invitación (Long)
 * - companyId: ID de la empresa (Long)
 * - companyName: Nombre de la empresa (String)
 * - inviterName: Nombre del owner que invita (String)
 * - role: Rol ofrecido (String, ej: "PROFESSIONAL")
 * 
 * Esta estrategia:
 * - Genera mensaje personalizado con nombre de empresa y quien invita
 * - Establece URL de acción para ver/responder la invitación
 * - Marca como requiere acción (aceptar/rechazar)
 * - Establece expiración de 7 días
 * 
 * Aplica Single Responsibility Principle - solo maneja invitaciones de profesionales.
 */
@Slf4j
@Component("professionalInvitationStrategy")
public class ProfessionalInvitationStrategy implements NotificationStrategy {

    private static final int EXPIRATION_DAYS = 7;

    @Override
    public void process(Notification notification) {
        // Validar que tenga los datos necesarios
        if (notification.getData() == null || notification.getData().isEmpty()) {
            log.error("ProfessionalInvitation notification {} missing data", notification.getId());
            throw new IllegalStateException("Notification data is required for PROFESSIONAL_INVITATION type");
        }

        log.info("Processing PROFESSIONAL_INVITATION notification for user {}", 
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));

        // Aquí se podría agregar lógica adicional si es necesario
        // Por ejemplo: enviar email, crear registro adicional, etc.
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String companyName = (String) data.get("companyName");
        String inviterName = (String) data.get("inviterName");

        // Copy parametrizado por rol(es).
        // Multi-rol: "rolesLabel" viene de buildRolesLabel() en el servicio.
        // Fallback legacy: "role" (single) → "profesional" o "supervisor".
        // Default "profesional" para retrocompatibilidad con notificaciones previas sin datos de rol.
        String roleText = resolveRoleText(data);

        if (companyName == null || inviterName == null) {
            return "Has recibido una invitación para ser " + roleText + " en una empresa.";
        }

        return String.format(
            "%s te ha invitado a unirte como %s a %s. " +
            "Puedes aceptar o rechazar esta invitación en los próximos %d días.",
            inviterName,
            roleText,
            companyName,
            EXPIRATION_DAYS
        );
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object invitationId = data.get("invitationId");
        if (invitationId == null) {
            log.warn("Missing invitationId in notification data");
            return "/notifications";
        }

        return "/invitations/" + invitationId;
    }

    @Override
    public boolean requiresAction() {
        return true; // Requiere que el usuario acepte o rechace
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String companyName = (String) data.get("companyName");

        // Mismo criterio multi-rol que formatMessage.
        String roleText = resolveRoleText(data);

        if (companyName != null) {
            return "Nueva invitación de " + companyName;
        }

        return "Nueva invitación como " + roleText;
    }

    /**
     * Resuelve el texto de rol para el copy de notificaciones.
     *
     * Precedencia:
     * 1. "rolesLabel" si está en data (ej: "profesional y supervisor") — multi-rol.
     * 2. "role" legacy (single) — retrocompat con notificaciones previas.
     * 3. "profesional" como default seguro.
     */
    private String resolveRoleText(Map<String, Object> data) {
        // rolesLabel fue agregado por ProfessionalInvitationServiceImpl.inviteProfessional()
        // para invitaciones multi-rol. Tiene precedencia sobre "role".
        String rolesLabel = (String) data.get("rolesLabel");
        if (rolesLabel != null && !rolesLabel.isBlank()) {
            return rolesLabel;
        }
        // Fallback legacy: "role" single
        return "SUPERVISOR".equals(data.get("role")) ? "supervisor" : "profesional";
    }

    @Override
    public Integer getExpirationDays() {
        return EXPIRATION_DAYS;
    }
}
