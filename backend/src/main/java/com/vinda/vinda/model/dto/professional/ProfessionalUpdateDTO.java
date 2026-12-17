package com.vinda.vinda.model.dto.professional;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalUpdateDTO {
    
    @Size(min = 2, max = 100, message = "El nombre debe tener entre 2 y 100 caracteres")
    private String fullName;
    
    private String phone;
    
    private String bio;
    
    private Integer defaultSlotMinutes;
    
    private String timezone;
    
    private Integer minHoursBeforeChangeOrCancel;
}

