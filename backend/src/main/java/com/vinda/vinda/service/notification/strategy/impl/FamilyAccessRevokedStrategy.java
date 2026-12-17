package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de acceso de tutela REVOCADO.
 *
 * Escenarios:
 * - El familiar B removió al tutor A de su lista de tutores.
 * - El tutor A eliminó al familiar B (se notifica a B si tiene cuenta).
 *
 * Solo informativa (no requiere acción).
 *
 * Datos esperados:
 * - revokedByName   : String — Nombre de quien revocó el acceso
 * - revokedByEmail  : String — Email de quien revocó
 * - memberName      : String — Nombre del familiar en cuestión
 * - revokedByTutor  : Boolean — true si lo eliminó el tutor, false si lo revocó el familiar
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares - Fase 3)
 */
@Slf4j
@Component("familyAccessRevokedStrategy")
public class FamilyAccessRevokedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FAMILY_ACCESS_REVOKED notification for user {}",
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        boolean revokedByTutor = Boolean.TRUE.equals(data.get("revokedByTutor"));
        String memberName      = String.valueOf(data.getOrDefault("memberName", "el familiar"));
        String revokedByName   = String.valueOf(data.getOrDefault("revokedByName", "El usuario"));

        if (revokedByTutor) {
            // El tutor eliminó al familiar → notificar al familiar vinculado
            return String.format(
                "%s eliminó el vínculo de tutela de \"%s\". " +
                "Ya no tendrás acceso a ese calendario.",
                revokedByName, memberName
            );
        }
        // El familiar revocó el acceso → notificar al tutor
        return String.format(
            "%s revocó tu acceso como tutor de \"%s\". " +
            "Ya no podés ver ni gestionar sus turnos.",
            revokedByName, memberName
        );
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/family-members";
    }

    @Override
    public boolean requiresAction() {
        return false; // Solo informativa
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        boolean revokedByTutor = Boolean.TRUE.equals(data.get("revokedByTutor"));
        String memberName      = String.valueOf(data.getOrDefault("memberName", "familiar"));
        return revokedByTutor
            ? "🔗 Vínculo de tutela eliminado"
            : "🔗 Acceso a \"" + memberName + "\" revocado";
    }

    @Override
    public Integer getExpirationDays() {
        return 30;
    }
}

