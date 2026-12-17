package com.vinda.vinda.model.dto.coordination;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FriendCalSlotDTO {
    private LocalDate date;
    private LocalTime startTime;
    private LocalTime endTime;
    private boolean busy;
    private String priority;
    private String title;
    private String location;
}
