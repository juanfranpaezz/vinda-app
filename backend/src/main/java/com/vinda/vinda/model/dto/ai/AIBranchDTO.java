package com.vinda.vinda.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO for a branch (location) of a company, used by the AI receptionist.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AIBranchDTO {

    private Long id;
    private String name;
    private String address;
    private String city;
    private String phone;
    private String timezone;
    private Boolean isVirtual;
}
