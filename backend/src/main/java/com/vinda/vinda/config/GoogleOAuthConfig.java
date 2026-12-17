package com.vinda.vinda.config;

import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.calendar.CalendarScopes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Google OAuth2 configuration for Calendar integration.
 *
 * Scopes: calendar.readonly ONLY (read events for slot exclusion).
 * NOT requesting "calendar.events" (write-capable) or "calendar" (full access).
 * Principle of least privilege — F-03 fix (security review 2026-04-18).
 *
 * Environment variables (see application.properties):
 *   GOOGLE_CLIENT_ID     — OAuth2 client ID from Google Cloud Console
 *   GOOGLE_CLIENT_SECRET — OAuth2 client secret from Google Cloud Console
 *   GOOGLE_REDIRECT_URI  — Callback URL registered in Google Cloud Console
 */
@Configuration
public class GoogleOAuthConfig {

    /**
     * Read-only scope is sufficient for listing events (calendarClient.events().list()).
     * calendar.events was removed — it grants CREATE/UPDATE/DELETE on Google Calendar
     * which we never use. Smaller blast radius if token is stolen + cleaner consent screen.
     * If event-write is needed in V2, add calendar.events here with explicit justification.
     * F-03 fix: scope minimization per security review 2026-04-18.
     */
    public static final List<String> CALENDAR_SCOPES = List.of(
            CalendarScopes.CALENDAR_READONLY
    );

    @Value("${google.oauth.client-id:TBD}")
    private String clientId;

    @Value("${google.oauth.client-secret:TBD}")
    private String clientSecret;

    @Value("${google.oauth.redirect-uri:http://localhost:8080/api/gcal/callback}")
    private String redirectUri;

    public String getClientId() {
        return clientId;
    }

    public String getClientSecret() {
        return clientSecret;
    }

    public String getRedirectUri() {
        return redirectUri;
    }

    /**
     * Builds the GoogleAuthorizationCodeFlow used to generate consent URLs and exchange codes.
     *
     * setAccessType("offline") is required to receive a refresh token on first authorization.
     * setApprovalPrompt("force") forces the consent screen every time so we always get a refresh token,
     * even if the user previously authorized (important for token rotation).
     */
    @Bean
    public GoogleAuthorizationCodeFlow googleAuthorizationCodeFlow() {
        GoogleClientSecrets.Details details = new GoogleClientSecrets.Details()
                .setClientId(clientId)
                .setClientSecret(clientSecret);

        GoogleClientSecrets clientSecrets = new GoogleClientSecrets()
                .setInstalled(details);

        return new GoogleAuthorizationCodeFlow.Builder(
                new NetHttpTransport(),
                GsonFactory.getDefaultInstance(),
                clientSecrets,
                CALENDAR_SCOPES
        )
        .setAccessType("offline")
        // "force" ensures a refresh_token is always returned, even for repeat authorizations
        .setApprovalPrompt("force")
        .build();
    }
}
