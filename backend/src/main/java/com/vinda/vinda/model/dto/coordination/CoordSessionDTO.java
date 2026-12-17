package com.vinda.vinda.model.dto.coordination;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CoordSessionDTO {
    private Long id;
    private Long creatorId;
    private String creatorName;
    private String title;
    private String status;
    private LocalDate dateRangeStart;
    private LocalDate dateRangeEnd;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private List<CoordParticipantDTO> participants;
    private List<CoordinationGhostBlockResponseDTO> myGhostBlocks;
}
