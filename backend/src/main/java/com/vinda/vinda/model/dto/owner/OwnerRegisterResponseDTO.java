package com.vinda.vinda.model.dto.owner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO de respuesta para registro de dueño.
 * 
 * Aplica Builder Pattern para construcción flexible.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OwnerRegisterResponseDTO {
    private Long userId;
    private String email;
    private Boolean emailVerified;
    private String message;
    /** true if the verification email was successfully sent; false if SMTP failed. */
    @Builder.Default
    private boolean emailSent = true;
}

