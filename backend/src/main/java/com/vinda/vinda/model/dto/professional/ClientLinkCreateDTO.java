package com.vinda.vinda.model.dto.professional;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ClientLinkCreateDTO {

    @NotBlank(message = "El email del cliente es obligatorio")
    @Email(message = "El email debe tener un formato válido")
    private String clientEmail;

    private String internalNotes;

    /**
     * Optional: professional-supplied display name. Applied to the client's
     * UserAccount only when the account has no full name set (e.g. the client
     * was created via quick-link and never completed their profile).
     */
    private String fullName;

    /**
     * Optional: professional-supplied phone. Applied to the client's
     * UserAccount only when the account has no phone set.
     */
    private String phone;
}
