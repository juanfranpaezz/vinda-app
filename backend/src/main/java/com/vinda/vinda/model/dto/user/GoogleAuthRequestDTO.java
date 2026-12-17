package com.vinda.vinda.model.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

/**
 * Request DTO for Google OAuth authentication.
 * Phase 1: CLIENT role only.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GoogleAuthRequestDTO {

    /**
     * Google ID token obtained from the frontend (web: Google Sign-In SDK,
     * mobile: @react-native-google-signin/google-signin).
     * The backend MUST verify this token against Google's tokeninfo endpoint.
     *
     * Google ID tokens are JWTs: header.payload.signature.
     * Typical length is 900–1500 chars. We cap at 4096 to prevent DoS via
     * oversized tokens being appended to the tokeninfo URL as a query parameter.
     */
    @NotBlank(message = "El ID token de Google es requerido")
    @Size(max = 4096, message = "El ID token de Google es demasiado largo")
    private String idToken;
}
