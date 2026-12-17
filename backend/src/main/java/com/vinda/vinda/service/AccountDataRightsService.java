package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.account.DataExportDTO;

/**
 * Data subject rights service — Ley 25.326 Arts. 14/15/16.
 *
 * Art 14: right of access (export-my-data).
 * Art 15: right to know data origin and recipients.
 * Art 16: right to rectification and suppression (delete-request / cancel-delete-request).
 *
 * All methods are scoped to the requesting user (userId from JWT — never a path param
 * that could be tampered with by the caller).
 */
public interface AccountDataRightsService {

    /**
     * Schedules the requesting user's account for deletion.
     * Sets deleteRequestedAt = now(); HardDeleteScheduler enforces the 30-day grace.
     * Idempotent: calling when already scheduled is a no-op (returns same timestamp).
     *
     * @param userId JWT subject — never trust a client-supplied userId path param
     * @return ISO-8601 timestamp of when the hard delete will execute (now + 30 days)
     */
    String requestAccountDeletion(Long userId);

    /**
     * Cancels a pending deletion request.
     * Clears deleteRequestedAt = null. No-op if no pending request.
     *
     * @param userId JWT subject
     */
    void cancelAccountDeletion(Long userId);

    /**
     * Exports all personal data held for the user.
     * Triggers audit log entry "DATA_EXPORTED" with userId + timestamp.
     *
     * Includes: profile, appointments (as client), consent records across all companies.
     *
     * @param userId JWT subject
     * @return DataExportDTO with all personal data — serialize to JSON for download
     */
    DataExportDTO exportMyData(Long userId);
}
