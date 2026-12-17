package com.vinda.vinda.model.dto.gcal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response DTO for GET /api/gcal/status.
 * Reports whether the professional has connected their Google Calendar and last sync time.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoogleCalendarStatusDTO {

    /** Whether the professional has an active Google Calendar connection in this company. */
    private boolean connected;

    /** Scopes granted, e.g. "calendar.readonly". Null if not connected. */
    private String scope;

    /** Last time events were fetched from Google Calendar. Null if never synced. */
    private LocalDateTime lastSyncAt;

    /** UTC timestamp when the current access token expires. Null if not connected. */
    private LocalDateTime expiresAt;
}
