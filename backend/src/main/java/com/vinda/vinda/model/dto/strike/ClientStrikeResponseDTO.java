package com.vinda.vinda.model.dto.strike;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientStrikeResponseDTO {
    
    private Long id;
    private Long clientId;
    private String clientName;
    private String clientEmail;
    private Long companyId;
    private String companyName;
    private int strikeCount;
    private int noShowCount;
    private LocalDateTime lastStrikeAt;
    private String lastStrikeReason;
    private String notes;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private List<StrikeEventDTO> events;
}

