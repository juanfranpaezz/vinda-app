package com.vinda.vinda.mapper;

import com.vinda.vinda.model.dto.substitution.SubstitutionResponseDTO;
import com.vinda.vinda.model.entity.ProfessionalSubstitution;
import org.springframework.stereotype.Component;

@Component
public class SubstitutionMapper {

    public SubstitutionResponseDTO toDTO(ProfessionalSubstitution entity) {
        return SubstitutionResponseDTO.builder()
                .id(entity.getId())
                .companyId(entity.getCompany() != null ? entity.getCompany().getId() : null)
                .originalProfessionalId(entity.getOriginalProfessional() != null
                        ? entity.getOriginalProfessional().getId() : null)
                .originalProfessionalName(entity.getOriginalProfessional() != null
                        ? entity.getOriginalProfessional().getFullName() : null)
                .substituteProfessionalId(entity.getSubstituteProfessional() != null
                        ? entity.getSubstituteProfessional().getId() : null)
                .substituteProfessionalName(entity.getSubstituteProfessional() != null
                        ? entity.getSubstituteProfessional().getFullName() : null)
                .startDate(entity.getStartDate())
                .endDate(entity.getEndDate())
                .reason(entity.getReason())
                .isActive(entity.getIsActive())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
