package com.vinda.vinda.model.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Payload carrying a step-up token credential.
 *
 * Used internally by ActionTokenService.verify() and requireValidToken() — the latter
 * is called by each destructive endpoint via X-Action-Token-Id / X-Action-Token headers.
 * The /verify HTTP endpoint was removed (REVIEW-01, 2026-04-19): destructive endpoints
 * self-verify; a separate pre-flight endpoint was dead code.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActionTokenVerifyDTO {

    /** ID returned by /request. Used to load the ActionToken row. */
    @NotNull(message = "El tokenId es requerido")
    private Long tokenId;

    /**
     * Plaintext token returned by /request. Verified via BCrypt against stored hash.
     * Single-use: verify() marks usedAt and rejects any future calls with the same tokenId.
     */
    @NotBlank(message = "El token es requerido")
    @Size(max = 128, message = "Token inválido")
    private String rawToken;

    /** Action the frontend intends to execute. Must match the action stored on the token. */
    @NotBlank(message = "La acción es requerida")
    @Size(max = 80, message = "El nombre de acción no puede superar 80 caracteres")
    private String action;
}
