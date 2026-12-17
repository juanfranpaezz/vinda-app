package com.vinda.vinda.model.dto.schedule;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Información básica de sala para DTOs.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomBasicInfoDTO {
    private Long id;
    private String name;
    private Long branchId;
    private String branchName;
    private Integer capacity;
}

