package com.vinda.vinda.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO with company information for the AI receptionist.
 * Used by Claude to introduce the business and answer client questions.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AICompanyInfoDTO {

    private Long companyId;
    private String name;
    private String description;
    private String phone;
    private String contactEmail;
    private String websiteUrl;
    private String category;
    private Boolean isActive;
    private Boolean isTemporarilyClosed;
    private String closureMessage;
    private List<AIServiceDTO> services;
    private List<AIBranchDTO> branches;
}
