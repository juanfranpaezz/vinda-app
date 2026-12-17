package com.vinda.vinda.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO para mostrar detalles completos de un profesional (vista del owner).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalDetailDTO {
    
    private Long id;
    
    private String fullName;
    private String email;
    private String phone;
    private String bio;
    private String avatarUrl;
    
    /**
     * Lista de empresas donde trabaja este profesional.
     */
    private List<CompanySummaryDTO> companies;
    
    /**
     * Permisos de gestión de horarios en MI empresa.
     */
    private Boolean allowsScheduleManagement;
}

