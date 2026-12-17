package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de solicitud de tutela familiar.
 *
 * Escenario: El tutor A registró al usuario B como su familiar dependiente.
 * B recibe esta notificación para aceptar o rechazar el vínculo.
 *
 * REQUIERE ACCIÓN: el familiar debe aceptar o rechazar la solicitud.
 *
 * Datos esperados en el mapa:
 * - tutorRelationId : Long  — ID de la relación FamilyMemberTutor
 * - tutorName       : String — Nombre completo del tutor (o email si no tiene nombre)
 * - tutorEmail      : String — Email del tutor
 * - registeredName  : String — Cómo el tutor registró el nombre del familiar
 * - relationship    : String — Tipo de relación (CHILD, PARENT, etc.)
 * - isDependent     : Boolean — true = gestión completa, false = solo vista
 * - isMinor         : Boolean — true si fue marcado como menor de edad
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares - Fase 3)
 */
@Slf4j
@Component("familyTutorRequestStrategy")
public class FamilyTutorRequestStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FAMILY_TUTOR_REQUEST notification for user {}",
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String tutorName     = String.valueOf(data.getOrDefault("tutorName", "Alguien"));
        boolean isDependent  = Boolean.TRUE.equals(data.get("isDependent"));

        if (isDependent) {
            return String.format(
                "%s quiere registrarte como familiar y pide gestión completa de tus turnos " +
                "(puede reservar y cancelar turnos a tu nombre). " +
                "Andá a \"Mis Familiares\" para aceptar o rechazar.",
                tutorName
            );
        }
        return String.format(
            "%s quiere registrarte como familiar para poder ver tu calendario de turnos. " +
            "Andá a \"Mis Familiares\" para aceptar o rechazar.",
            tutorName
        );
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/family-members";
    }

    @Override
    public boolean requiresAction() {
        return true; // El familiar debe aceptar o rechazar
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String tutorName = String.valueOf(data.getOrDefault("tutorName", "Alguien"));
        return "🔔 Solicitud de tutela de " + tutorName;
    }

    @Override
    public Integer getExpirationDays() {
        return 30; // Expira en 30 días si no se responde
    }
}

