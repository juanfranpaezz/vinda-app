package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.PersonalEvent;
import com.vinda.vinda.model.entity.PersonalEventReminderSent;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.multitenancy.TenantContext;
import com.vinda.vinda.repository.PersonalEventReminderSentRepository;
import com.vinda.vinda.repository.PersonalEventRepository;
import com.vinda.vinda.service.PersonalEventService;
import com.vinda.vinda.service.RealTimeNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Recordatorios in-app para eventos personales (config por evento: minutos antes del inicio).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonalEventReminderScheduler {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final PersonalEventRepository personalEventRepository;
    private final PersonalEventReminderSentRepository reminderSentRepository;
    private final PersonalEventService personalEventService;
    private final RealTimeNotificationService realTimeNotificationService;

    @Scheduled(cron = "0 */5 * * * *", zone = "America/Argentina/Buenos_Aires")
    public void sendPersonalEventReminders() {
        TenantContext.clear();
        ZoneId artZone = ZoneId.of("America/Argentina/Buenos_Aires");
        LocalDate today = LocalDate.now(artZone);
        LocalDate rangeEnd = today.plusDays(2);

        // WAVE-B4 fix CAT09-P-006 (audit 2026-04-25): bounded query — only events with reminders
        // active in the [today, today+2d] window. Used to load ALL future events with reminders enabled.
        List<PersonalEvent> events = personalEventRepository.findReminderCandidatesInRange(
                today, rangeEnd,
                com.vinda.vinda.model.enums.PersonalEventRecurrence.NONE);
        if (events.isEmpty()) {
            return;
        }

        for (PersonalEvent e : events) {
            Integer mins = e.getReminderMinutesBefore();
            if (mins == null || mins < 5) {
                continue;
            }
            List<LocalDate> occurrences = personalEventService.expandOccurrenceDatesForRange(e, today, rangeEnd);
            for (LocalDate od : occurrences) {
                try {
                    // WAVE-B4 fix CAT09-P-006: pass the already-loaded entity (was: findById refetch inside trySendForOccurrence).
                    trySendForOccurrence(e, od, mins);
                } catch (Exception ex) {
                    log.error("[PersonalReminders] personalEventId={} date={}: {}", e.getId(), od, ex.getMessage());
                }
            }
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void trySendForOccurrence(PersonalEvent e, LocalDate occurrenceDate, int minutesBefore) {
        // Defensive re-check: the entity was loaded in the parent transaction's session, but reminderEnabled
        // can have been toggled off in the gap between scheduler tick and this REQUIRES_NEW tx. Cheap read
        // (default_batch_fetch_size=20 batches relations).
        if (e == null || !Boolean.TRUE.equals(e.getReminderEnabled())) {
            return;
        }

        LocalDateTime start = occurrenceDate.atTime(e.getStartTime());
        LocalDateTime now = ZonedDateTime.now(ZoneId.of("America/Argentina/Buenos_Aires")).toLocalDateTime();
        if (!start.isAfter(now)) {
            return;
        }

        LocalDateTime reminderAt = start.minusMinutes(minutesBefore);
        LocalDateTime windowStart = reminderAt.minusMinutes(5);
        LocalDateTime windowEnd = reminderAt.plusMinutes(5);
        if (now.isBefore(windowStart) || now.isAfter(windowEnd)) {
            return;
        }

        if (!tryMarkSent(e, occurrenceDate)) {
            return;
        }

        Map<String, Object> data = new HashMap<>();
        data.put("personalEventId", e.getId());
        data.put("title", e.getTitle() != null && !e.getTitle().isBlank() ? e.getTitle().trim() : "Evento");
        data.put("eventDate", occurrenceDate.format(DATE_FMT));
        data.put("startTime", e.getStartTime().format(TIME_FMT));
        data.put("minutesBefore", minutesBefore);
        if (e.getLocation() != null) {
            data.put("location", e.getLocation());
        }
        data.put("expiresAt", start.plusHours(2).toString());

        try {
            realTimeNotificationService.createAndSendNotification(
                    e.getUserAccount(), NotificationType.PERSONAL_EVENT_REMINDER, data);
            log.debug("[PersonalReminders] Enviado eventId={} date={}", e.getId(), occurrenceDate);
        } catch (Exception ex) {
            log.error("[PersonalReminders] Error enviando eventId={}: {}", e.getId(), ex.getMessage());
        }
    }

    private boolean tryMarkSent(PersonalEvent event, LocalDate occurrenceDate) {
        try {
            reminderSentRepository.save(PersonalEventReminderSent.builder()
                    .personalEvent(event)
                    .occurrenceDate(occurrenceDate)
                    .sentAt(TimezoneUtils.nowDateTimeFallback())
                    .build());
            return true;
        } catch (DataIntegrityViolationException e) {
            log.debug("[PersonalReminders] Ya enviado eventId={} date={}", event.getId(), occurrenceDate);
            return false;
        }
    }
}
