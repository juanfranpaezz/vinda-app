package com.vinda.vinda.util.ical;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
/**
 * Genera un archivo .ics (iCalendar) mínimo sin dependencias externas.
 * DTSTART/DTEND en hora local (floating) para máxima compatibilidad con apps de calendario.
 */
public final class IcsFormatter {

    private static final DateTimeFormatter LOCAL_DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter UTC_DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    private IcsFormatter() {}

    public static String escapeText(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return raw
                .replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n");
    }

    public static String buildVEvent(
            long appointmentId,
            String summary,
            String description,
            String location,
            LocalDate date,
            LocalTime startTime,
            LocalTime endTime) {
        if (date == null || startTime == null) {
            throw new IllegalArgumentException("date y startTime son obligatorios para .ics");
        }
        LocalTime end = endTime != null ? endTime : startTime.plusHours(1);
        LocalDateTime startDt = LocalDateTime.of(date, startTime);
        LocalDateTime endDt = LocalDateTime.of(date, end);
        if (!endDt.isAfter(startDt)) {
            endDt = startDt.plusHours(1);
        }

        String uid = "vinda-appointment-" + appointmentId + "@vinda.local";
        String dtStamp = UTC_DT.format(LocalDateTime.now().atOffset(ZoneOffset.UTC));

        StringBuilder sb = new StringBuilder();
        sb.append("BEGIN:VCALENDAR\r\n");
        sb.append("VERSION:2.0\r\n");
        sb.append("PRODID:-//VINDA//Cliente//ES\r\n");
        sb.append("CALSCALE:GREGORIAN\r\n");
        sb.append("METHOD:PUBLISH\r\n");
        sb.append("BEGIN:VEVENT\r\n");
        appendLine(sb, "UID:" + escapeText(uid));
        appendLine(sb, "DTSTAMP:" + dtStamp);
        appendLine(sb, "DTSTART:" + LOCAL_DT.format(startDt));
        appendLine(sb, "DTEND:" + LOCAL_DT.format(endDt));
        appendLine(sb, "SUMMARY:" + escapeText(summary != null ? summary : "Turno VINDA"));
        if (description != null && !description.isBlank()) {
            appendLine(sb, "DESCRIPTION:" + escapeText(description));
        }
        if (location != null && !location.isBlank()) {
            appendLine(sb, "LOCATION:" + escapeText(location));
        }
        sb.append("BEGIN:VALARM\r\n");
        sb.append("ACTION:DISPLAY\r\n");
        sb.append("DESCRIPTION:Recordatorio VINDA\r\n");
        sb.append("TRIGGER:-PT1H\r\n");
        sb.append("END:VALARM\r\n");
        sb.append("END:VEVENT\r\n");
        sb.append("END:VCALENDAR\r\n");
        return sb.toString();
    }

    private static void appendLine(StringBuilder sb, String line) {
        sb.append(line).append("\r\n");
    }
}
