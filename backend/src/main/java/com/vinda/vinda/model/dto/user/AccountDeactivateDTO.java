package com.vinda.vinda.model.dto.user;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AccountDeactivateDTO {

    @NotBlank(message = "La contraseña es obligatoria para confirmar la baja")
    private String currentPassword;
}
