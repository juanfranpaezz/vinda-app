package com.vinda.vinda.model.dto.membership;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * Resultado de la verificación de un QR de membresía.
 * Devuelto al owner cuando escanea el QR de un cliente.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MembershipVerifyResponseDTO {

    private Long membershipId;
    private String clientName;
    private String clientEmail;
    private String planName;
    private String planDescription;
    private String status;
    private LocalDate startDate;
    private LocalDate endDate;
    /** true si la membresía está ACTIVE y endDate >= hoy */
    private Boolean valid;
    /** Mensaje de estado legible por humano */
    private String statusMessage;
}
