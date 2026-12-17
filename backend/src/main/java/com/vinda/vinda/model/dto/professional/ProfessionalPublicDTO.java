package com.vinda.vinda.model.dto.professional;

import com.vinda.vinda.model.dto.schedule.ScheduleResponseDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO para información pública del profesional.
 * Contiene solo información que puede ser visible públicamente.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalPublicDTO {
    private Long id;
    private Long companyId;
    private String fullName;
    private String bio;
    private String avatarUrl;
    private List<ScheduleResponseDTO> schedule;
}

