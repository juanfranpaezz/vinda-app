package com.vinda.vinda.model.dto.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AccountEmailChangeDTO {

    @NotBlank(message = "La contraseña actual es obligatoria")
    private String currentPassword;

    @NotBlank(message = "El nuevo correo es obligatorio")
    @Email(message = "El correo no es válido")
    @Size(max = 255)
    private String newEmail;
}
