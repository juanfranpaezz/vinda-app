package com.vinda.vinda.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.InvalidEntityException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

/**
 * Verifies Google ID tokens by calling Google's tokeninfo endpoint.
 *
 * We intentionally use the tokeninfo endpoint (not the google-auth-library)
 * to avoid adding the google-api-client dependency to the classpath.
 * The endpoint is officially supported by Google for server-side validation.
 *
 * Security guarantees:
 *  - Google signs the token; we verify 'aud' matches our client ID
 *  - We verify 'exp' is not expired (Google does this server-side)
 *  - We verify 'email_verified' is true
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleOAuthService {

    private static final String TOKENINFO_URL =
            "https://oauth2.googleapis.com/tokeninfo?id_token=";

    @Value("${google.client.id:}")
    private String googleClientId;

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    /**
     * Holds the verified claims extracted from a Google ID token.
     */
    public record GoogleUserInfo(
            String googleId,   // 'sub' claim
            String email,
            String name,
            String pictureUrl,
            boolean emailVerified
    ) {}

    /**
     * Verifies the Google ID token and returns the user's claims.
     *
     * SECURITY (REVIEW-1): google.client.id MUST be configured. If it is blank,
     * the audience check cannot be performed and any Google token (from any app) would be
     * accepted. We fail-fast rather than silently degrading to an insecure mode.
     *
     * @param idToken The raw ID token from the frontend
     * @return Verified GoogleUserInfo
     * @throws InvalidEntityException if the token is invalid, expired, or for the wrong audience
     */
    public GoogleUserInfo verifyToken(String idToken) {
        // REVIEW-1 fix: reject entirely if client ID is not configured — skipping
        // the audience check would accept tokens issued for ANY Google application.
        if (googleClientId.isBlank()) {
            log.error("Google OAuth is not configured: google.client.id is missing or empty. " +
                    "Set the GOOGLE_CLIENT_ID environment variable.");
            throw new InvalidEntityException(
                    "La autenticación con Google no está disponible en este momento.");
        }

        // NOTE (REVIEW-6): The id_token is sent as a URL query parameter because
        // Google's tokeninfo endpoint does not support POST. This means the token
        // MAY appear in HTTP access logs if outbound request logging is enabled.
        // Ensure no verbose HTTP client logging is active in production.
        // Token TTL is ~1 hour, limiting the exposure window.
        String url = TOKENINFO_URL + idToken;
        String responseBody;

        try {
            responseBody = restTemplate.getForObject(url, String.class);
        } catch (Exception e) {
            log.warn("Google tokeninfo call failed: {}", e.getMessage());
            throw new InvalidEntityException("Token de Google inválido o expirado.");
        }

        if (responseBody == null) {
            throw new InvalidEntityException("Respuesta vacía de Google al verificar el token.");
        }

        JsonNode json;
        try {
            json = objectMapper.readTree(responseBody);
        } catch (Exception e) {
            log.error("Failed to parse Google tokeninfo response", e);
            throw new InvalidEntityException("Error al procesar la respuesta de Google.");
        }

        // Check for error field in response
        // REVIEW-13 fix: log the raw error_description for server-side diagnostics but
        // do NOT include it in the user-facing message — Google's descriptions are generally
        // safe but we should not create a dependency on that remaining true.
        if (json.has("error_description")) {
            String errorMsg = json.path("error_description").asText();
            log.warn("Google tokeninfo error: {}", errorMsg);
            throw new InvalidEntityException("Token de Google inválido o expirado.");
        }

        // Validate audience (aud) against our client ID
        // Only enforce if google.client.id is configured (skip in tests/dev if empty)
        String aud = json.path("aud").asText("");
        if (!googleClientId.isBlank() && !googleClientId.equals(aud)) {
            log.warn("Google token audience mismatch. Expected: {}, Got: {}", googleClientId, aud);
            throw new InvalidEntityException("El token de Google no corresponde a esta aplicación.");
        }

        // Validate email_verified
        boolean emailVerified = "true".equalsIgnoreCase(json.path("email_verified").asText("false"));
        if (!emailVerified) {
            throw new InvalidEntityException("La cuenta de Google no tiene el email verificado.");
        }

        String googleId = json.path("sub").asText("");
        String email = json.path("email").asText("");
        String name = json.path("name").asText("");
        String picture = json.path("picture").asText(null);

        if (googleId.isBlank() || email.isBlank()) {
            throw new InvalidEntityException("El token de Google no contiene información suficiente.");
        }

        log.debug("Google token verified for email: {}", email);
        return new GoogleUserInfo(googleId, email, name, picture, true);
    }
}
