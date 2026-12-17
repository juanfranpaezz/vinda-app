package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.client.ClientAgendaEventDTO;
import com.vinda.vinda.model.dto.client.PersonalEventRequestDTO;
import com.vinda.vinda.model.dto.client.PersonalEventResponseDTO;
import com.vinda.vinda.model.entity.PersonalEvent;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.PersonalEventRecurrence;
import com.vinda.vinda.repository.PersonalEventRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PersonalEventService {

    private static final String DEFAULT_TITLE = "Evento";

    private final PersonalEventRepository personalEventRepository;
    private final UserAccountRepository userAccountRepository;

    @Transactional(readOnly = true)
    public List<PersonalEventResponseDTO> listForUser(Long userId, LocalDate start, LocalDate end) {
        List<PersonalEvent> rows = personalEventRepository.findForAgendaExpansion(
                userId, start, end, PersonalEventRecurrence.NONE);
        return rows.stream().map(this::toResponse).collect(Collectors.toList());
    }

    /**
     * Fechas de ocurrencia del evento (incl. recurrencia) dentro del rango inclusivo.
     */
    @Transactional(readOnly = true)
    public List<LocalDate> expandOccurrenceDatesForRange(PersonalEvent e, LocalDate rangeStart, LocalDate rangeEnd) {
        return expandOccurrenceDates(e, rangeStart, rangeEnd);
    }

    @Transactional(readOnly = true)
    public List<ClientAgendaEventDTO> buildAgendaEvents(Long userId, LocalDate start, LocalDate end) {
        List<PersonalEvent> rows = personalEventRepository.findForAgendaExpansion(
                userId, start, end, PersonalEventRecurrence.NONE);
        List<ClientAgendaEventDTO> out = new ArrayList<>();
        for (PersonalEvent e : rows) {
            out.addAll(expandToAgendaDtos(e, start, end));
        }
        out.sort(Comparator.comparing(ClientAgendaEventDTO::getDate).thenComparing(ClientAgendaEventDTO::getStartTime));
        return out;
    }

    private List<ClientAgendaEventDTO> expandToAgendaDtos(PersonalEvent e, LocalDate rangeStart, LocalDate rangeEnd) {
        List<LocalDate> dates = expandOccurrenceDates(e, rangeStart, rangeEnd);
        List<ClientAgendaEventDTO> list = new ArrayList<>();
        String displayTitle = resolveTitle(e.getTitle());
        for (LocalDate d : dates) {
            list.add(ClientAgendaEventDTO.builder()
                    .id(e.getId())
                    .title(displayTitle)
                    .date(d)
                    .startTime(e.getStartTime())
                    .endTime(e.getEndTime())
                    .type("CUSTOM_EVENT")
                    .priority(e.getPriority().name())
                    .location(e.getLocation())
                    .notes(e.getNotes())
                    .build());
        }
        return list;
    }

    private List<LocalDate> expandOccurrenceDates(PersonalEvent e, LocalDate rangeStart, LocalDate rangeEnd) {
        LocalDate seriesEnd = e.getRecurrenceEndDate() != null
                ? e.getRecurrenceEndDate()
                : e.getDate().plusYears(1);
        LocalDate effectiveEnd = seriesEnd.isBefore(rangeEnd) ? seriesEnd : rangeEnd;

        if (e.getRecurrence() == PersonalEventRecurrence.NONE) {
            if (e.getDate().isBefore(rangeStart) || e.getDate().isAfter(rangeEnd)) {
                return List.of();
            }
            return List.of(e.getDate());
        }

        List<LocalDate> out = new ArrayList<>();
        switch (e.getRecurrence()) {
            case DAILY -> {
                LocalDate d = e.getDate().isBefore(rangeStart) ? rangeStart : e.getDate();
                while (!d.isAfter(effectiveEnd)) {
                    if (!d.isBefore(rangeStart) && !d.isAfter(rangeEnd)) {
                        out.add(d);
                    }
                    d = d.plusDays(1);
                }
            }
            case WEEKLY -> {
                LocalDate d = e.getDate();
                while (d.isBefore(rangeStart)) {
                    d = d.plusWeeks(1);
                }
                while (!d.isAfter(effectiveEnd)) {
                    if (!d.isBefore(rangeStart) && !d.isAfter(rangeEnd)) {
                        out.add(d);
                    }
                    d = d.plusWeeks(1);
                }
            }
            case MONTHLY -> {
                int dom = e.getDate().getDayOfMonth();
                LocalDate d = e.getDate();
                while (d.isBefore(rangeStart)) {
                    d = nextMonthSameDay(d, dom);
                }
                while (!d.isAfter(effectiveEnd)) {
                    if (!d.isBefore(rangeStart) && !d.isAfter(rangeEnd)) {
                        out.add(d);
                    }
                    d = nextMonthSameDay(d, dom);
                }
            }
            case YEARLY -> {
                LocalDate d = e.getDate();
                while (d.isBefore(rangeStart)) {
                    d = d.plusYears(1);
                }
                while (!d.isAfter(effectiveEnd)) {
                    if (!d.isBefore(rangeStart) && !d.isAfter(rangeEnd)) {
                        out.add(d);
                    }
                    d = d.plusYears(1);
                }
            }
            default -> {
            }
        }
        return out;
    }

    private LocalDate nextMonthSameDay(LocalDate current, int dayOfMonth) {
        YearMonth ym = YearMonth.from(current).plusMonths(1);
        int last = ym.lengthOfMonth();
        return ym.atDay(Math.min(dayOfMonth, last));
    }

    @Transactional(readOnly = true)
    public PersonalEventResponseDTO getById(Long userId, Long id) {
        PersonalEvent e = personalEventRepository.findByIdAndUserAccountId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Evento no encontrado"));
        return toResponse(e);
    }

    @Transactional
    public PersonalEventResponseDTO create(Long userId, PersonalEventRequestDTO dto) {
        validateTimes(dto);
        UserAccount user = userAccountRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        PersonalEvent e = PersonalEvent.builder()
                .userAccount(user)
                .title(normalizeTitle(dto.getTitle()))
                .date(dto.getDate())
                .startTime(dto.getStartTime())
                .endTime(dto.getEndTime())
                .priority(dto.getPriority())
                .recurrence(dto.getRecurrence() != null ? dto.getRecurrence() : PersonalEventRecurrence.NONE)
                .recurrenceEndDate(resolveRecurrenceEnd(dto))
                .location(trimToNull(dto.getLocation()))
                .locationPlaceId(trimToNull(dto.getLocationPlaceId()))
                .locationLat(dto.getLocationLat())
                .locationLng(dto.getLocationLng())
                .notes(trimToNull(dto.getNotes()))
                .groupEventId(dto.getGroupEventId())
                .build();

        applyReminderFields(e, dto);

        e = personalEventRepository.save(e);
        log.info("Personal event created id={} userId={}", e.getId(), userId);
        return toResponse(e);
    }

    @Transactional
    public PersonalEventResponseDTO update(Long userId, Long id, PersonalEventRequestDTO dto) {
        validateTimes(dto);
        PersonalEvent e = personalEventRepository.findByIdAndUserAccountId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Evento no encontrado"));

        e.setTitle(normalizeTitle(dto.getTitle()));
        e.setDate(dto.getDate());
        e.setStartTime(dto.getStartTime());
        e.setEndTime(dto.getEndTime());
        e.setPriority(dto.getPriority());
        e.setRecurrence(dto.getRecurrence() != null ? dto.getRecurrence() : PersonalEventRecurrence.NONE);
        e.setRecurrenceEndDate(resolveRecurrenceEnd(dto));
        e.setLocation(trimToNull(dto.getLocation()));
        e.setLocationPlaceId(trimToNull(dto.getLocationPlaceId()));
        e.setLocationLat(dto.getLocationLat());
        e.setLocationLng(dto.getLocationLng());
        e.setNotes(trimToNull(dto.getNotes()));
        applyReminderFields(e, dto);

        e = personalEventRepository.save(e);
        return toResponse(e);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        PersonalEvent e = personalEventRepository.findByIdAndUserAccountId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Evento no encontrado"));
        personalEventRepository.delete(e);
    }

    private void validateTimes(PersonalEventRequestDTO dto) {
        if (!dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La hora de fin debe ser posterior al inicio");
        }
    }

    private void applyReminderFields(PersonalEvent e, PersonalEventRequestDTO dto) {
        boolean on = Boolean.TRUE.equals(dto.getReminderEnabled());
        e.setReminderEnabled(on);
        if (!on) {
            e.setReminderMinutesBefore(null);
            return;
        }
        Integer m = dto.getReminderMinutesBefore();
        if (m == null || m < 5 || m > 10_080) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Recordatorio: indicar minutos entre 5 y 10080 (7 días)");
        }
        e.setReminderMinutesBefore(m);
    }

    private LocalDate resolveRecurrenceEnd(PersonalEventRequestDTO dto) {
        if (dto.getRecurrence() == null || dto.getRecurrence() == PersonalEventRecurrence.NONE) {
            return null;
        }
        if (dto.getRecurrenceEndDate() != null) {
            return dto.getRecurrenceEndDate();
        }
        return dto.getDate().plusYears(1);
    }

    private String normalizeTitle(String title) {
        String t = trimToNull(title);
        return t; // null = usar default solo al exponer
    }

    private String resolveTitle(String stored) {
        String t = trimToNull(stored);
        return t != null ? t : DEFAULT_TITLE;
    }

    private String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private PersonalEventResponseDTO toResponse(PersonalEvent e) {
        return PersonalEventResponseDTO.builder()
                .id(e.getId())
                .title(resolveTitle(e.getTitle()))
                .date(e.getDate())
                .startTime(e.getStartTime())
                .endTime(e.getEndTime())
                .priority(e.getPriority())
                .recurrence(e.getRecurrence())
                .recurrenceEndDate(e.getRecurrenceEndDate())
                .location(e.getLocation())
                .locationPlaceId(e.getLocationPlaceId())
                .locationLat(e.getLocationLat())
                .locationLng(e.getLocationLng())
                .reminderEnabled(Boolean.TRUE.equals(e.getReminderEnabled()))
                .reminderMinutesBefore(e.getReminderMinutesBefore())
                .notes(e.getNotes())
                .createdAt(e.getCreatedAt())
                .updatedAt(e.getUpdatedAt())
                .build();
    }
}
