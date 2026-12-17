package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de ausencia de profesional (#23).
 *
 * Datos esperados en el mapa:
 * - absenceId         : Long
 * - professionalName  : String
 * - startDate         : String (dd/MM/yyyy)
 * - endDate           : String (dd/MM/yyyy)
 * - appointmentId     : Long
 * - appointmentDate   : String (dd/MM/yyyy)
 * - startTime         : String (HH:mm)
 * - serviceName       : String
 * - expiresAtHours    : String  (p.ej. "24")
 */
@Slf4j
@Component("professionalAbsenceStrategy")
public class ProfessionalAbsenceStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("[ProfessionalAbsence] Notificación {} procesada para usuario {}",
                notification.getId(), PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String name = String.valueOf(data.getOrDefault("professionalName", "tu profesional"));
        return "Ausencia de " + name;
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String name    = String.valueOf(data.getOrDefault("professionalName", "el profesional"));
        String date    = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time    = String.valueOf(data.getOrDefault("startTime", ""));
        String service = String.valueOf(data.getOrDefault("serviceName", "el servicio"));
        String hours   = String.valueOf(data.getOrDefault("expiresAtHours", "24"));

        return String.format(
                "%s no estará disponible para tu turno de %s del %s a las %s. " +
                "Tenés %s horas para reprogramarlo o cancelarlo; pasado ese plazo " +
                "el turno se cancelará automáticamente sin penalidad.",
                name, service, date, time, hours);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/appointments";
    }

    @Override
    public boolean requiresAction() {
        return true;
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
