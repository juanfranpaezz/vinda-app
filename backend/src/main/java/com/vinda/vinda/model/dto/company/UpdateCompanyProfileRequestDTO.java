package com.vinda.vinda.model.dto.company;

import lombok.Data;

/**
 * DTO para actualizar los campos de perfil público de una empresa (muro).
 * Todos los campos son opcionales: solo se actualizan los que se envíen (non-null).
 */
@Data
public class UpdateCompanyProfileRequestDTO {
    private String description;
    private String profilePictureUrl;
    private String coverPictureUrl;
    private String websiteUrl;
    private String phone;
    private String contactEmail;
}
