package com.vinda.vinda.model.dto.walkin;

import com.vinda.vinda.model.enums.WalkInMatchStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WalkInClientResponseDTO {
    private Long id;
    private Long companyId;
    private String fullName;
    private String phone;
    private String email;
    private String notes;
    private WalkInMatchStatus matchStatus;
    private Long createdByUserId;
    private String createdByUserName;
    private Long linkedClientProfileId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long appointmentCount;
}
