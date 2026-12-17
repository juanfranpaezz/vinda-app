package com.vinda.vinda.model.dto.ai;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request DTO for creating an appointment through the AI receptionist.
 * Creates a walk-in client if the client doesn't have an account.
 *
 * PUBLIC endpoint (no auth) — all string fields bounded per INPUT-VALIDATION P0 to prevent
 * DoS via large payload and account enumeration via malformed email values.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AICreateAppointmentRequestDTO {

    @NotNull(message = "El ID del turno es obligatorio")
    private Long appointmentId;

    /**
     * ID del CompanyConsumerLink (para consumer paths que requieren consent validation).
     * NULLABLE para backward compat con V1 AI flow donde no se valida consent.
     * V2 WAB pipeline deberá pasarlo SIEMPRE — si null, D-SEC-4 authorization se omite.
     * TODO(D-SEC-4): Hacer @NotNull cuando todos los callers (WA bot, future pipelines) lo pasen.
     */
    private Long linkId;

    @NotBlank(message = "El nombre del cliente es obligatorio")
    private String clientName;

    // @Email: clientEmail stored in DB as walk-in record from untrusted source — format enforcement required
    // @Size(max=255): matches standard email column length (VARCHAR 255)
    @Email(message = "El email debe tener un formato válido")
    @Size(max = 255, message = "El email no puede superar los 255 caracteres")
    private String clientEmail;

    // @Size(max=50): phone numbers never exceed 20 digits in practice; 50 gives generous margin
    @Size(max = 50, message = "El teléfono no puede superar los 50 caracteres")
    private String clientPhone;

    // @Size(max=1000): notes stored in DB; public endpoint so stricter limit than authenticated paths
    @Size(max = 1000, message = "Las notas no pueden superar los 1000 caracteres")
    private String notes;
}
