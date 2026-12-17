package com.vinda.vinda.utils;

import com.vinda.vinda.model.entity.Branch;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("TimezoneUtils")
class TimezoneUtilsTest {

    @Nested
    @DisplayName("zoneOf(Branch)")
    class ZoneOfBranch {

        @Test
        @DisplayName("Branch con timezone válido → devuelve ZoneId correcto")
        void validTimezone_returnsCorrectZone() {
            Branch branch = Branch.builder()
                    .timezone("America/New_York").build();
            assertEquals(ZoneId.of("America/New_York"), TimezoneUtils.zoneOf(branch));
        }

        @Test
        @DisplayName("Branch null → devuelve fallback (Argentina)")
        void nullBranch_returnsFallback() {
            assertEquals(TimezoneUtils.FALLBACK_ZONE, TimezoneUtils.zoneOf((Branch) null));
        }

        @Test
        @DisplayName("Branch con timezone null → devuelve fallback")
        void nullTimezone_returnsFallback() {
            Branch branch = Branch.builder().timezone(null).build();
            assertEquals(TimezoneUtils.FALLBACK_ZONE, TimezoneUtils.zoneOf(branch));
        }

        @Test
        @DisplayName("Branch con timezone vacío → devuelve fallback")
        void emptyTimezone_returnsFallback() {
            Branch branch = Branch.builder().timezone("").build();
            assertEquals(TimezoneUtils.FALLBACK_ZONE, TimezoneUtils.zoneOf(branch));
        }

        @Test
        @DisplayName("Branch con timezone inválido → devuelve fallback")
        void invalidTimezone_returnsFallback() {
            Branch branch = Branch.builder().timezone("Invalid/Zone").build();
            assertEquals(TimezoneUtils.FALLBACK_ZONE, TimezoneUtils.zoneOf(branch));
        }
    }

    @Nested
    @DisplayName("zoneOf(String)")
    class ZoneOfString {

        @Test
        @DisplayName("Timezone string válido → devuelve ZoneId")
        void validString_returnsZone() {
            assertEquals(ZoneId.of("Europe/Madrid"), TimezoneUtils.zoneOf("Europe/Madrid"));
        }

        @Test
        @DisplayName("null → devuelve fallback")
        void nullString_returnsFallback() {
            assertEquals(TimezoneUtils.FALLBACK_ZONE, TimezoneUtils.zoneOf((String) null));
        }
    }

    @Nested
    @DisplayName("nowDate / nowDateTime")
    class NowMethods {

        @Test
        @DisplayName("nowDate(Branch) devuelve fecha del branch, no del server")
        void nowDate_usesBranchTimezone() {
            Branch branch = Branch.builder()
                    .timezone("Pacific/Auckland").build();

            LocalDate branchDate = TimezoneUtils.nowDate(branch);
            LocalDate aucklandDate = LocalDate.now(ZoneId.of("Pacific/Auckland"));

            assertEquals(aucklandDate, branchDate);
        }

        @Test
        @DisplayName("nowDateTime(Branch) devuelve hora del branch, no del server")
        void nowDateTime_usesBranchTimezone() {
            Branch branch = Branch.builder()
                    .timezone("Pacific/Auckland").build();

            LocalDateTime branchNow = TimezoneUtils.nowDateTime(branch);
            LocalDateTime aucklandNow = LocalDateTime.now(ZoneId.of("Pacific/Auckland"));

            // Dentro de 2 segundos de diferencia (test timing)
            assertTrue(java.time.Duration.between(branchNow, aucklandNow).abs().getSeconds() < 2);
        }

        @Test
        @DisplayName("nowDateFallback devuelve fecha en Buenos Aires timezone")
        void nowDateFallback_usesArgentinaTimezone() {
            LocalDate fallback = TimezoneUtils.nowDateFallback();
            LocalDate argentina = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));
            assertEquals(argentina, fallback);
        }

        @Test
        @DisplayName("nowDateTimeFallback devuelve hora en Buenos Aires timezone")
        void nowDateTimeFallback_usesArgentinaTimezone() {
            LocalDateTime fallback = TimezoneUtils.nowDateTimeFallback();
            LocalDateTime argentina = LocalDateTime.now(ZoneId.of("America/Argentina/Buenos_Aires"));
            assertTrue(java.time.Duration.between(fallback, argentina).abs().getSeconds() < 2);
        }

        @Test
        @DisplayName("nowDate(String) con timezone válido")
        void nowDateString_usesGivenTimezone() {
            LocalDate result = TimezoneUtils.nowDate("Asia/Tokyo");
            LocalDate tokyo = LocalDate.now(ZoneId.of("Asia/Tokyo"));
            assertEquals(tokyo, result);
        }
    }

    @Nested
    @DisplayName("Multi-TZ V1.0 — Branch.timezone flows through to DTOs")
    class BranchTimezoneFlows {
        // Estos tests validan la INVARIANTE central del fix multi-TZ: el campo
        // Branch.timezone DEBE estar presente como String IANA en la entidad, porque
        // los DTOs (AppointmentResponseDTO, AvailableAppointmentDTO, AvailabilitySlotDTO)
        // lo leen de ahí para emitirlo al frontend. Si Branch.getTimezone() devuelve null
        // o un string inválido, el mapper enviaría null al frontend y se rompería
        // dual-display silenciosamente.

        @Test
        @DisplayName("Branch nuevo (default) tiene timezone Argentina")
        void newBranch_hasDefaultArgentinaTimezone() {
            Branch branch = Branch.builder().name("Test Branch").build();
            // Default @Builder.Default → "America/Argentina/Buenos_Aires"
            assertEquals("America/Argentina/Buenos_Aires", branch.getTimezone());
        }

        @Test
        @DisplayName("Branch con timezone NY → getTimezone retorna IANA NY")
        void branchWithNYTimezone_returnsNY() {
            Branch branch = Branch.builder()
                    .name("NY Office")
                    .timezone("America/New_York")
                    .build();
            assertEquals("America/New_York", branch.getTimezone());
            // Asegurar que la zona es parseable por TimezoneUtils
            assertEquals(ZoneId.of("America/New_York"), TimezoneUtils.zoneOf(branch));
        }

        @Test
        @DisplayName("Branch con timezone inválido → zoneOf cae a fallback, getTimezone retorna el string raw")
        void branchWithInvalidTimezone_zoneOfFallback_butGetterReturnsRaw() {
            Branch branch = Branch.builder()
                    .name("Bad TZ")
                    .timezone("Foo/Bar")
                    .build();
            // El getter retorna lo que se persistió (importante: el mapper lo envía tal cual)
            assertEquals("Foo/Bar", branch.getTimezone());
            // Pero zoneOf protege la lógica de fecha/hora del server
            assertEquals(TimezoneUtils.FALLBACK_ZONE, TimezoneUtils.zoneOf(branch));
        }
    }
}
