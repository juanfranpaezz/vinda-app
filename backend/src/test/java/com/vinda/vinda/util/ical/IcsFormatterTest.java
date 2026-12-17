package com.vinda.vinda.util.ical;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class IcsFormatterTest {

    @Test
    void escapeText_escapesSpecialChars() {
        assertThat(IcsFormatter.escapeText("a;b,c\\d\ne"))
                .isEqualTo("a\\;b\\,c\\\\d\\ne");
    }

    @Test
    void buildVEvent_containsSummaryLocationAndAlarm() {
        String ics = IcsFormatter.buildVEvent(
                42L,
                "Corte — Pelu",
                "Profesional: Ana\nSucursal: Centro",
                "Av. Siempre Viva 123",
                LocalDate.of(2026, 4, 10),
                LocalTime.of(15, 30),
                LocalTime.of(16, 0));

        assertThat(ics)
                .contains("BEGIN:VCALENDAR")
                .contains("END:VCALENDAR")
                .contains("BEGIN:VEVENT")
                .contains("UID:vinda-appointment-42@vinda.local")
                .contains("SUMMARY:Corte — Pelu")
                .contains("LOCATION:Av. Siempre Viva 123")
                .contains("DESCRIPTION:Profesional: Ana\\nSucursal: Centro")
                .contains("DTSTART:20260410T153000")
                .contains("DTEND:20260410T160000")
                .contains("BEGIN:VALARM")
                .contains("TRIGGER:-PT1H")
                .contains("END:VALARM");
    }

    @Test
    void buildVEvent_extendsEndWhenEndBeforeStart() {
        String ics = IcsFormatter.buildVEvent(
                1L,
                "X",
                null,
                null,
                LocalDate.of(2026, 1, 1),
                LocalTime.of(10, 0),
                LocalTime.of(9, 0));
        assertThat(ics).contains("DTEND:20260101T110000");
    }
}
