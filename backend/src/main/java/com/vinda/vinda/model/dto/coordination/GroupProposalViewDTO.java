package com.vinda.vinda.model.dto.coordination;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GroupProposalViewDTO {
    private Long id;
    private Long proposedById;
    private String proposedByName;
    private LocalDate date;
    private LocalTime startTime;
    private LocalTime endTime;
    private String message;
    private String status;
    private List<ProposalVoteViewDTO> responses;
    private LocalDateTime createdAt;
}
