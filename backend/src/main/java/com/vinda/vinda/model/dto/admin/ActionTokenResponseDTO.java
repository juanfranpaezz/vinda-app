package com.vinda.vinda.model.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response for POST /api/admin/action-token/request.
 *
 * tokenId + rawToken are the credential the frontend sends via headers
 * X-Action-Token-Id / X-Action-Token to each destructive admin endpoint.
 * Each destructive endpoint calls requireValidToken() internally — there is no
 * separate /verify endpoint (removed, REVIEW-01, 2026-04-19).
 *
 * Security note: rawToken is a one-time secret — returned exactly once and never
 * stored in plaintext server-side. Treat it like a short-lived password.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActionTokenResponseDTO {

    /** Database ID of the ActionToken record. Sent back on verify to look up the hash. */
    private Long tokenId;

    /**
     * Plaintext token (UUID). Server stores only the BCrypt hash.
     * Frontend must send this within the 5-minute TTL.
     */
    private String rawToken;

    /** When the token will stop being accepted. */
    private LocalDateTime expiresAt;

    /** Action this token authorises. Frontend can display confirmation text. */
    private String action;
}
