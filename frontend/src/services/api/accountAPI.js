/**
 * Account Data Rights API — Ley 25.326 Arts. 14/15/16 (OR-08).
 *
 * Endpoints:
 *   POST /api/account/delete-request          → Art. 16 — schedule deletion with 30-day grace
 *   POST /api/account/cancel-delete-request   → Art. 16 — cancel pending deletion
 *   GET  /api/account/export-my-data          → Art. 14 — download full personal data JSON
 *
 * Note: export-my-data returns a Blob (not JSON) so the caller can trigger a browser download.
 * Uses responseType: 'blob' for the export call; all others use default JSON.
 */
import { api } from '../httpClient';

export const accountAPI = {
  /**
   * Schedules the account for deletion after a 30-day grace period.
   * Returns { requestedAt, scheduledDeleteAt, message }.
   * Idempotent: repeated calls return the same scheduledDeleteAt.
   */
  requestAccountDeletion: () =>
    api.post('/account/delete-request'),

  /**
   * Cancels a pending deletion request.
   * No-op if no request is pending.
   */
  cancelAccountDeletion: () =>
    api.post('/account/cancel-delete-request'),

  /**
   * Downloads all personal data as a JSON blob.
   * Returns a Blob — caller must create an object URL and trigger download.
   *
   * Backend sends Content-Disposition: attachment; filename="vinda-mis-datos-YYYY-MM-DD.json"
   * We request responseType: 'blob' so axios passes the raw bytes through.
   */
  exportMyData: () =>
    // responseType blob: bypasses JSON parsing so the caller gets raw bytes for File download
    api.get('/account/export-my-data', { responseType: 'blob' }),
};

export default accountAPI;
