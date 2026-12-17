package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.gcal.GoogleCalendarStatusDTO;
import com.vinda.vinda.model.value.TimeRange;

import java.time.LocalDate;
import java.util.List;

/**
 * Service for Google Calendar OAuth2 integration.
 *
 * Responsibilities:
 * 1. OAuth2 flow: generate consent URL, handle callback, store tokens.
 * 2. Token lifecycle: refresh expired access tokens transparently.
 * 3. Event fetching: return busy TimeRanges for slot exclusion in AvailabilityService.
 * 4. Disconnect: revoke token and delete stored credentials.
 *
 * Graceful degradation contract (review_criteria: API falla → degradar gracefully):
 *   fetchBusyRanges() MUST NEVER throw — on any network/API error it logs WARN and returns empty list.
 *   This ensures slot generation is never blocked by Google being unavailable.
 */
public interface GoogleCalendarService {

    /**
     * Generates the Google OAuth2 consent URL for a professional to connect their calendar.
     *
     * @param professionalId Professional requesting the connection
     * @param companyId      Company context (multi-tenant)
     * @return Full Google consent URL with state parameter encoding professionalId+companyId
     */
    String getAuthUrl(Long professionalId, Long companyId);

    /**
     * Handles the OAuth2 callback from Google.
     * Exchanges the authorization code for access+refresh tokens and persists them.
     *
     * @param code          Authorization code returned by Google
     * @param professionalId Professional who initiated the OAuth flow
     * @param companyId     Company context
     */
    void handleCallback(String code, Long professionalId, Long companyId);

    /**
     * Returns the busy TimeRanges from Google Calendar for a professional on a given date.
     *
     * Used by AvailabilityService.buildAvailableRanges() to subtract GCal events from slots.
     * NEVER throws — returns empty list on any failure (network down, token revoked, etc.)
     * and logs a WARN so the professional's slots are still generated.
     *
     * @param professionalId Professional whose calendar to query
     * @param companyId      Company context (multi-tenant)
     * @param date           Date to fetch events for (local date, professional's timezone)
     * @return List of occupied TimeRanges — may be empty (not connected, error, or no events)
     */
    List<TimeRange> fetchBusyRanges(Long professionalId, Long companyId, LocalDate date);

    /**
     * Validates and consumes a CSRF nonce generated during the OAuth /connect flow.
     *
     * The nonce is generated in getAuthUrl(), stored in a Caffeine cache with 5-minute TTL,
     * and must be verified in /callback before exchanging the authorization code.
     * Single-use: the nonce is removed from the cache on a successful match.
     *
     * F-01 fix: prevents CSRF attacks where an attacker can forge a callback URL with
     * a predictable state parameter and bind an arbitrary Google account to a victim's profile.
     *
     * @param nonce UUID string extracted from the state parameter in the callback
     * @return true if the nonce is present in the cache (not expired, not already used); false otherwise
     */
    boolean validateAndConsumeNonce(String nonce);

    /**
     * Disconnects the Google Calendar integration for a professional.
     * Attempts to revoke the token with Google, then deletes it from the database.
     *
     * @param professionalId Professional disconnecting
     * @param companyId      Company context
     */
    void disconnect(Long professionalId, Long companyId);

    /**
     * Returns the current connection status for a professional.
     *
     * @param professionalId Professional to check
     * @param companyId      Company context
     * @return Status DTO with connected flag, scopes, and last sync timestamp
     */
    GoogleCalendarStatusDTO getStatus(Long professionalId, Long companyId);
}
