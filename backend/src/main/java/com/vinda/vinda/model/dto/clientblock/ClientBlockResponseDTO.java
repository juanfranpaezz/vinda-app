package com.vinda.vinda.model.dto.clientblock;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientBlockResponseDTO {
    private Long id;
    private Long clientId;
    private String clientName;
    private Long companyId;
    private String reason;
    private Long blockedByUserId;
    private boolean active;
    private LocalDateTime blockedAt;
    private LocalDateTime unblockRequestedAt;
    private String unblockMessage;
}
