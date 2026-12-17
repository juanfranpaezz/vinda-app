package com.vinda.vinda.model.dto.coordination;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class NewCoordinationSessionDTO {
    @NotNull
    @Size(min = 1, max = 7)
    private List<Long> friendUserIds;

    @NotNull
    private LocalDate dateRangeStart;

    @NotNull
    private LocalDate dateRangeEnd;

    private String title;
}
