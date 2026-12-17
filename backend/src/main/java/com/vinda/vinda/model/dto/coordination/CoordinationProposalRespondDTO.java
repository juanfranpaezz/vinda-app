package com.vinda.vinda.model.dto.coordination;

import com.vinda.vinda.model.enums.CoordinationVoteType;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;

@Data
public class CoordinationProposalRespondDTO {
    @NotNull
    private CoordinationVoteType response;
    private Long flexibleEventId;
    private LocalDate counterDate;
    private LocalTime counterStartTime;
    private LocalTime counterEndTime;
    /** Opcional al contraproponer. */
    private String message;
}
