package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Recordatorio in-app para eventos personales del calendario.
 *
 * Datos: personalEventId, title, eventDate (dd/MM/yyyy), startTime (HH:mm), minutesBefore, location (opcional).
 */
@Slf4j
@Component("personalEventReminderStrategy")
public class PersonalEventReminderStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.debug("Processing PERSONAL_EVENT_REMINDER for user {}",
                notification.getUserAccount() != null ? PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()) : "?");
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String title = String.valueOf(data.getOrDefault("title", "Evento"));
        String date = String.valueOf(data.getOrDefault("eventDate", ""));
        String time = String.valueOf(data.getOrDefault("startTime", ""));
        Integer mins = data.get("minutesBefore") instanceof Number n ? n.intValue() : null;
        String loc = (String) data.get("location");

        String when;
        if (mins == null) {
            when = "pronto";
        } else if (mins >= 60 && mins % 60 == 0) {
            int h = mins / 60;
            when = h == 1 ? "en 1 hora" : "en " + h + " horas";
        } else {
            when = "en " + mins + " minutos";
        }

        String base = String.format("Recordatorio: \"%s\" el %s a las %s (%s).", title, date, time, when);
        if (loc != null && !loc.isBlank()) {
            return base + " 📍 " + loc.trim();
        }
        return base;
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object id = data.get("personalEventId");
        return id != null ? "/client/calendar" : "/client/calendar";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        Integer mins = data.get("minutesBefore") instanceof Number n ? n.intValue() : null;
        if (mins == null) return "🔔 Evento personal";
        if (mins <= 30) return "🔔 Evento personal en " + mins + " min";
        if (mins < 120) return "🔔 Evento personal pronto";
        return "🔔 Recordatorio: evento personal";
    }

    @Override
    public Integer getExpirationDays() {
        return null;
    }
}
