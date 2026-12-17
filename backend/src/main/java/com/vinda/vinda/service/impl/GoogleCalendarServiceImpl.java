package com.vinda.vinda.service.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeRequestUrl;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeTokenRequest;
import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.googleapis.auth.oauth2.GoogleRefreshTokenRequest;
import com.google.api.client.googleapis.auth.oauth2.GoogleCredential;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.calendar.Calendar;
import com.google.api.services.calendar.model.Event;
import com.google.api.services.calendar.model.Events;
import com.vinda.vinda.config.GoogleOAuthConfig;
import com.vinda.vinda.exception.NotFoundException;
import com.vinda.vinda.model.dto.gcal.GoogleCalendarStatusDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.GoogleCalendarToken;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.value.TimeRange;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.GoogleCalendarTokenRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.GoogleCalendarService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Implementation of GoogleCalendarService.
 *
 * Graceful degradation: fetchBusyRanges() catches ALL exceptions and returns empty list
 * so that slot generation is never blocked by Google API unavailability (review_criteria).
 *
 * Token refresh: done inside refreshIfNeeded() which is called before every API use.
 * If refresh fails (token revoked), the token is marked as expired and an empty list returned.
 *
 * State encoding in OAuth URL: "state" param = "{professionalId}:{companyId}"
 * This lets the callback handler route back to the correct professional+company without
 * storing server-side session state.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleCalendarServiceImpl implements GoogleCalendarService {

    private static final String APPLICATION_NAME = "VINDA";

    /**
     * QW-10 (2026-05-08): connect and read timeouts for all Google API HTTP calls.
     *
     * Without timeouts, a slow or unresponsive Google endpoint can hold a HikariCP DB
     * connection open indefinitely (GoogleCalendarServiceImpl is @Transactional and keeps
     * the connection during the entire fetchBusyRanges call). Under concurrent load this
     * exhausts the pool. 10s connect / 30s read are Google's own recommended defaults for
     * Calendar API (median p99 < 5s, 30s covers quota-backoff retry on the first call).
     *
     * Both constants are in milliseconds because the Google HTTP client library
     * (HttpRequest.setConnectTimeout / setReadTimeout) accepts milliseconds.
     */
    private static final int GCAL_CONNECT_TIMEOUT_MS = 10_000;  // 10 s
    private static final int GCAL_READ_TIMEOUT_MS    = 30_000;  // 30 s

    private final GoogleAuthorizationCodeFlow authFlow;
    private final GoogleOAuthConfig oauthConfig;
    private final GoogleCalendarTokenRepository tokenRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final CompanyRepository companyRepository;

    /**
     * Short-lived in-memory cache for OAuth2 CSRF nonces (F-01 fix).
     *
     * 5-minute TTL: Google's authorization code exchange window is ~10 min, so 5 min
     * is conservative enough to block replay attacks while covering legitimate slow connections.
     * Max 500 entries: one concurrent OAuth flow per user is normal; 500 guards against
     * memory exhaustion from DoS attempts hammering /connect.
     *
     * TODO: Migrate to Redis when VINDA scales beyond a single VPS instance.
     * In-memory cache is correct for single-node deployment (see reference_infrastructure.md).
     */
    private final Cache<String, Boolean> csrfNonceCache = Caffeine.newBuilder()
            .expireAfterWrite(5, TimeUnit.MINUTES)
            .maximumSize(500)
            .build();

    /**
     * R-PERF-03: Cache for GCal fetchBusyRanges results (BLOCKER-1 fix).
     *
     * Without this cache, every slot availability request for a GCal-connected professional
     * holds an open DB connection while waiting for Google API (200-800ms typical, up to 30s
     * on timeout). Under 5+ concurrent requests this can exhaust the HikariCP pool.
     *
     * Key: "{professionalId}:{companyId}:{date}" — granularity matches the query parameters.
     * TTL 5 min: GCal events rarely change within a 5-minute window; stale by at most one
     * event if someone adds a calendar entry mid-session (acceptable trade-off vs pool starvation).
     * Max 500: supports ~500 concurrent professional+date combinations before eviction (LRU).
     *
     * TODO: Migrate to Redis when VINDA scales beyond a single VPS instance.
     */
    private final Cache<String, List<TimeRange>> busyRangesCache = Caffeine.newBuilder()
            .expireAfterWrite(5, TimeUnit.MINUTES)
            .maximumSize(500)
            .build();

    // ── OAuth2 flow ───────────────────────────────────────────────────────────

    @Override
    public String getAuthUrl(Long professionalId, Long companyId) {
        // F-01: generate an unguessable CSRF nonce and store it in the short-TTL cache.
        // State format: "{nonce}:{professionalId}:{companyId}" — callback MUST verify the nonce
        // before exchanging the code. Without the nonce, any attacker who knows a victim's
        // professionalId could craft a valid callback URL (RFC 6749 §10.12 CSRF attack).
        String nonce = UUID.randomUUID().toString();
        csrfNonceCache.put(nonce, Boolean.TRUE);

        String state = nonce + ":" + professionalId + ":" + companyId;

        GoogleAuthorizationCodeRequestUrl requestUrl = authFlow.newAuthorizationUrl()
                .setRedirectUri(oauthConfig.getRedirectUri())
                .setState(state);

        String url = requestUrl.build();
        log.debug("Generated GCal auth URL for professional={} company={}", professionalId, companyId);
        return url;
    }

    @Override
    public boolean validateAndConsumeNonce(String nonce) {
        if (nonce == null || nonce.isBlank()) {
            return false;
        }
        // getIfPresent returns null if absent or expired — both cases are rejected.
        // invalidate() removes the entry so the nonce cannot be replayed (single-use).
        Boolean present = csrfNonceCache.getIfPresent(nonce);
        if (present == null) {
            return false;
        }
        csrfNonceCache.invalidate(nonce);
        return true;
    }

    @Override
    @Transactional
    public void handleCallback(String code, Long professionalId, Long companyId) {
        ProfessionalProfile professional = findProfessional(professionalId);
        Company company = findCompany(companyId);

        try {
            // QW-10: timeouts prevent indefinite hang if Google OAuth endpoint is slow/unresponsive.
            // google-api-client 2.x: timeout is NOT on GoogleAuthorizationCodeTokenRequest directly
            // (no setConnectTimeout method there). It must be set via HttpRequestInitializer on the
            // underlying HttpRequest. setRequestInitializer() IS the correct API at this version.
            GoogleTokenResponse tokenResponse = new GoogleAuthorizationCodeTokenRequest(
                    new com.google.api.client.http.javanet.NetHttpTransport(),
                    GsonFactory.getDefaultInstance(),
                    oauthConfig.getClientId(),
                    oauthConfig.getClientSecret(),
                    code,
                    oauthConfig.getRedirectUri()
            ).setRequestInitializer(req -> {
                req.setConnectTimeout(GCAL_CONNECT_TIMEOUT_MS);
                req.setReadTimeout(GCAL_READ_TIMEOUT_MS);
            }).execute();

            // Calculate expiry timestamp from "expires_in" seconds
            long expiresInSeconds = tokenResponse.getExpiresInSeconds() != null
                    ? tokenResponse.getExpiresInSeconds() : 3600L;
            LocalDateTime expiresAt = TimezoneUtils.nowDateTimeFallback().plusSeconds(expiresInSeconds);

            // Upsert: if already connected, update the tokens; otherwise create new row
            GoogleCalendarToken token = tokenRepository
                    .findByProfessionalAndCompany(professional, company)
                    .orElse(GoogleCalendarToken.builder()
                            .professional(professional)
                            .company(company)
                            .build());

            token.setAccessToken(tokenResponse.getAccessToken());
            // refreshToken is only present on first authorization (setApprovalPrompt("force") ensures it)
            if (tokenResponse.getRefreshToken() != null) {
                token.setRefreshToken(tokenResponse.getRefreshToken());
            }
            token.setExpiresAt(expiresAt);
            token.setScope(tokenResponse.getScope());

            tokenRepository.save(token);
            log.info("GCal token saved for professional={} company={}", professionalId, companyId);

        } catch (IOException e) {
            log.error("GCal OAuth callback failed for professional={} company={}: {}",
                    professionalId, companyId, e.getMessage());
            throw new RuntimeException("Error al conectar Google Calendar: " + e.getMessage(), e);
        }
    }

    // ── Token refresh ─────────────────────────────────────────────────────────

    /**
     * Refreshes the access token if it is expired or about to expire.
     * Updates the token row in place.
     *
     * @return true if the token is valid after this call; false if refresh failed
     *         (e.g. token revoked by user — caller should treat as disconnected).
     */
    private boolean refreshIfNeeded(GoogleCalendarToken token) {
        if (!token.isAccessTokenExpired()) {
            return true;
        }

        if (token.getRefreshToken() == null) {
            log.warn("GCal token id={} has no refresh token — cannot refresh", token.getId());
            return false;
        }

        try {
            // QW-10: timeouts prevent indefinite hang during token refresh if Google is slow.
            // Refresh failure (IOException) is handled by the caller — graceful degradation.
            // google-api-client 2.x: same pattern as handleCallback — setRequestInitializer is the
            // correct API to reach HttpRequest.setConnectTimeout / setReadTimeout (R-46).
            GoogleTokenResponse refreshed = new GoogleRefreshTokenRequest(
                    new com.google.api.client.http.javanet.NetHttpTransport(),
                    GsonFactory.getDefaultInstance(),
                    token.getRefreshToken(),
                    oauthConfig.getClientId(),
                    oauthConfig.getClientSecret()
            ).setRequestInitializer(req -> {
                req.setConnectTimeout(GCAL_CONNECT_TIMEOUT_MS);
                req.setReadTimeout(GCAL_READ_TIMEOUT_MS);
            }).execute();

            long expiresInSeconds = refreshed.getExpiresInSeconds() != null
                    ? refreshed.getExpiresInSeconds() : 3600L;
            token.setAccessToken(refreshed.getAccessToken());
            token.setExpiresAt(TimezoneUtils.nowDateTimeFallback().plusSeconds(expiresInSeconds));
            tokenRepository.save(token);

            log.debug("GCal access token refreshed for token id={}", token.getId());
            return true;

        } catch (IOException e) {
            // Token may have been revoked by the user in their Google account settings.
            // This is a normal lifecycle event — log WARN, not ERROR.
            log.warn("GCal token refresh failed for id={} (possibly revoked): {}", token.getId(), e.getMessage());
            return false;
        }
    }

    // ── Event fetching ────────────────────────────────────────────────────────

    @Override
    @Transactional
    public List<TimeRange> fetchBusyRanges(Long professionalId, Long companyId, LocalDate date) {
        // R-PERF-03: check cache before hitting Google API to avoid holding a DB connection
        // open during external HTTP latency (200-800ms). Cache key is stable per day.
        String cacheKey = professionalId + ":" + companyId + ":" + date;
        List<TimeRange> cached = busyRangesCache.getIfPresent(cacheKey);
        if (cached != null) {
            log.debug("GCal busyRanges cache HIT for professional={} company={} date={}", professionalId, companyId, date);
            return cached;
        }

        try {
            ProfessionalProfile professional = findProfessional(professionalId);
            Company company = findCompany(companyId);

            // Return empty (no GCal connected) — not an error, just no integration yet
            var tokenOpt = tokenRepository.findByProfessionalAndCompany(professional, company);
            if (tokenOpt.isEmpty()) {
                return Collections.emptyList();
            }

            GoogleCalendarToken token = tokenOpt.get();

            // Refresh access token if needed; if refresh fails, degrade gracefully
            if (!refreshIfNeeded(token)) {
                log.warn("GCal fetch skipped for professional={} company={}: token invalid/revoked. " +
                        "Slots will be generated without GCal exclusion.", professionalId, companyId);
                return Collections.emptyList();
            }

            // Use professional's timezone for date-to-instant conversion
            String timezone = professional.getTimezone() != null
                    ? professional.getTimezone() : "America/Argentina/Buenos_Aires";
            ZoneId zoneId = ZoneId.of(timezone);

            // Query window: full day in professional's timezone
            ZonedDateTime dayStart = date.atStartOfDay(zoneId);
            ZonedDateTime dayEnd = date.plusDays(1).atStartOfDay(zoneId);

            com.google.api.client.util.DateTime googleStart =
                    new com.google.api.client.util.DateTime(dayStart.toInstant().toEpochMilli());
            com.google.api.client.util.DateTime googleEnd =
                    new com.google.api.client.util.DateTime(dayEnd.toInstant().toEpochMilli());

            // Build Calendar client with the professional's access token.
            // QW-10: HttpRequestInitializer wraps the credential to inject connect+read timeouts
            // on every request made by the Calendar client. Without this, a stalled Google
            // connection holds the HikariCP DB connection open for the full @Transactional duration.
            @SuppressWarnings("deprecation")
            GoogleCredential credential = new GoogleCredential()
                    .setAccessToken(token.getAccessToken());

            com.google.api.client.http.HttpRequestInitializer timedInitializer = request -> {
                credential.initialize(request);
                request.setConnectTimeout(GCAL_CONNECT_TIMEOUT_MS);
                request.setReadTimeout(GCAL_READ_TIMEOUT_MS);
            };

            Calendar calendarClient = new Calendar.Builder(
                    GoogleNetHttpTransport.newTrustedTransport(),
                    GsonFactory.getDefaultInstance(),
                    timedInitializer
            ).setApplicationName(APPLICATION_NAME).build();

            // Fetch events from primary calendar only (can be extended to multiple calendars later)
            Events events = calendarClient.events().list("primary")
                    .setTimeMin(googleStart)
                    .setTimeMax(googleEnd)
                    .setSingleEvents(true) // expand recurring events into individual occurrences
                    .setOrderBy("startTime")
                    .execute();

            List<TimeRange> busyRanges = new ArrayList<>();
            if (events.getItems() != null) {
                for (Event event : events.getItems()) {
                    TimeRange range = eventToTimeRange(event, zoneId);
                    if (range != null) {
                        busyRanges.add(range);
                    }
                }
            }

            // Update last sync timestamp
            token.setLastSyncAt(TimezoneUtils.nowDateTimeFallback());
            tokenRepository.save(token);

            // R-PERF-03: store in cache so subsequent requests within the TTL window
            // return immediately without holding the DB connection during Google API latency
            busyRangesCache.put(cacheKey, Collections.unmodifiableList(busyRanges));
            log.debug("GCal fetched {} busy ranges for professional={} on {} (cache MISS, result cached)",
                    busyRanges.size(), professionalId, date);
            return busyRanges;

        } catch (Exception e) {
            // Graceful degradation: ANY failure (network, API quota, etc.) returns empty list.
            // Slot generation continues normally — professional is not penalized for Google downtime.
            // Note: we intentionally do NOT cache error results — next request should retry Google.
            log.warn("GCal fetchBusyRanges failed for professional={} company={} date={}: {}. " +
                    "Generating slots without GCal exclusion (graceful degradation).",
                    professionalId, companyId, date, e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * Converts a Google Calendar Event to a TimeRange for slot subtraction.
     *
     * Handles both timed events (dateTime) and all-day events (date).
     * All-day events block the entire day (00:00 – 23:59).
     * Events without a proper start/end are skipped (returns null).
     */
    private TimeRange eventToTimeRange(Event event, ZoneId zoneId) {
        try {
            if (event.getStart() == null || event.getEnd() == null) {
                return null;
            }

            LocalTime start;
            LocalTime end;

            if (event.getStart().getDateTime() != null) {
                // Timed event: convert epoch millis to local time in professional's timezone
                Instant startInstant = Instant.ofEpochMilli(event.getStart().getDateTime().getValue());
                Instant endInstant = Instant.ofEpochMilli(event.getEnd().getDateTime().getValue());
                start = startInstant.atZone(zoneId).toLocalTime();
                end = endInstant.atZone(zoneId).toLocalTime();
            } else if (event.getStart().getDate() != null) {
                // All-day event: block the full day so no slots are offered
                start = LocalTime.of(0, 0);
                end = LocalTime.of(23, 59);
            } else {
                return null;
            }

            // Skip zero-duration events (shouldn't happen but guard anyway)
            if (!end.isAfter(start)) {
                return null;
            }

            return new TimeRange(start, end);

        } catch (Exception e) {
            log.debug("Skipping malformed GCal event '{}': {}", event.getSummary(), e.getMessage());
            return null;
        }
    }

    // ── Disconnect ────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public void disconnect(Long professionalId, Long companyId) {
        ProfessionalProfile professional = findProfessional(professionalId);
        Company company = findCompany(companyId);

        var tokenOpt = tokenRepository.findByProfessionalAndCompany(professional, company);
        if (tokenOpt.isEmpty()) {
            log.debug("GCal disconnect called but no token found for professional={} company={}", professionalId, companyId);
            return; // idempotent — already disconnected
        }

        GoogleCalendarToken token = tokenOpt.get();

        // Attempt to revoke the token with Google (best-effort — don't fail if Google is down)
        if (token.getAccessToken() != null) {
            try {
                // QW-10: best-effort revocation; timeouts prevent blocking the disconnect flow.
                // If Google is unreachable within the timeout, the catch block cleans up locally.
                com.google.api.client.http.HttpRequest revokeRequest =
                        new com.google.api.client.http.javanet.NetHttpTransport()
                                .createRequestFactory()
                                .buildGetRequest(new com.google.api.client.http.GenericUrl(
                                        "https://oauth2.googleapis.com/revoke?token=" + token.getAccessToken()));
                revokeRequest.setConnectTimeout(GCAL_CONNECT_TIMEOUT_MS);
                revokeRequest.setReadTimeout(GCAL_READ_TIMEOUT_MS);
                revokeRequest.execute();
                log.debug("GCal token revoked with Google for professional={}", professionalId);
            } catch (Exception e) {
                // Best-effort revocation: if Google is unreachable, we still delete locally.
                // The token will expire naturally on Google's side after its TTL.
                log.warn("GCal token revocation with Google failed (will still delete locally): {}", e.getMessage());
            }
        }

        tokenRepository.delete(token);

        // R-PERF-03 (C-step): invalidate all cached busy-range entries for this professional+company
        // so that post-disconnect slot queries are not served from stale GCal data (up to TTL=5min).
        // LocalDate keys are unknown here, so we invalidate by prefix scan on the cache key set.
        busyRangesCache.asMap().keySet()
                .removeIf(key -> key.startsWith(professionalId + ":" + companyId + ":"));

        log.info("GCal token deleted for professional={} company={}", professionalId, companyId);
    }

    // ── Status ────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public GoogleCalendarStatusDTO getStatus(Long professionalId, Long companyId) {
        ProfessionalProfile professional = findProfessional(professionalId);
        Company company = findCompany(companyId);

        return tokenRepository.findByProfessionalAndCompany(professional, company)
                .map(token -> GoogleCalendarStatusDTO.builder()
                        .connected(true)
                        .scope(token.getScope())
                        .lastSyncAt(token.getLastSyncAt())
                        .expiresAt(token.getExpiresAt())
                        .build())
                .orElse(GoogleCalendarStatusDTO.builder()
                        .connected(false)
                        .build());
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private ProfessionalProfile findProfessional(Long professionalId) {
        return professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new NotFoundException("Professional not found: " + professionalId));
    }

    private Company findCompany(Long companyId) {
        return companyRepository.findById(companyId)
                .orElseThrow(() -> new NotFoundException("Company not found: " + companyId));
    }
}
