package com.vinda.vinda.model.dto.strike;

import com.vinda.vinda.model.enums.StrikeType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StrikeEventDTO {
    private Long id;
    private StrikeType type;
    private String reason;
    private boolean active;
    private LocalDateTime createdAt;
    private LocalDateTime annulledAt;
    private String annulledReason;
}
