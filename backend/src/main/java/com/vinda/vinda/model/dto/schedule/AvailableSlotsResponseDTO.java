package com.vinda.vinda.model.dto.schedule;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AvailableSlotsResponseDTO {
    private LocalDate date;
    private List<AvailableSlotDTO> slots;
    private Integer slotMinutes;

    /**
     * IANA timezone of the professional / branch whose slots are listed.
     * The slots' startTime/endTime are wall-clock LocalTime in this timezone.
     * Frontend uses it to convert to the browser TZ and show dual-render when they differ.
     * Critical for international bookings (Laura V1.0 — clients in USA/Spain).
     * NULL → frontend falls back to America/Argentina/Buenos_Aires.
     */
    private String timezone;
}

