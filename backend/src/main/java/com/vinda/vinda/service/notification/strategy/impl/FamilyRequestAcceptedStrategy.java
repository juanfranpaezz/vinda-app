package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de solicitud de tutela ACEPTADA.
 *
 * Escenario: El familiar B aceptó la solicitud del tutor A.
 * A recibe esta notificación informándole que ya puede gestionar/ver a B.
 *
 * Solo informativa (no requiere acción).
 *
 * Datos esperados:
 * - linkedUserName  : String — Nombre del familiar que aceptó
 * - linkedUserEmail : String — Email del familiar
 * - memberName      : String — Nombre con que fue registrado el familiar
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares - Fase 3)
 */
@Slf4j
@Component("familyRequestAcceptedStrategy")
public class FamilyRequestAcceptedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FAMILY_REQUEST_ACCEPTED notification for tutor {}",
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String linkedUserName = String.valueOf(data.getOrDefault("linkedUserName", "Tu familiar"));
        return String.format(
            "%s aceptó tu solicitud de tutela. Ahora podés ver y gestionar sus turnos " +
            "desde el selector de calendarios en el encabezado.",
            linkedUserName
        );
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/agenda"; // Redirige a la agenda para usar el switcher
    }

    @Override
    public boolean requiresAction() {
        return false; // Solo informativa
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String linkedUserName = String.valueOf(data.getOrDefault("linkedUserName", "Tu familiar"));
        return "✅ " + linkedUserName + " aceptó tu solicitud";
    }

    @Override
    public Integer getExpirationDays() {
        return 30;
    }
}

