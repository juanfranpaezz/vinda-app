import { httpClient } from './httpClient';

/**
 * WAVE-B7 fix CAT08-02/03/09 (audit 2026-04-25).
 * Mobile parity for Ley 25.326 Arts 14/16 (data export + account deletion).
 *
 * Backend endpoints (AccountDataRightsController.java):
 *   GET  /api/account/export-my-data        — Art 14: full personal data JSON
 *   POST /api/account/delete-request        — Art 16: schedule deletion + 30d grace
 *   POST /api/account/cancel-delete-request — Art 16: cancel pending deletion
 *
 * All endpoints resolve userId from JWT (no userId in URL — prevents IDOR).
 */

/** Mirror of backend DataExportDTO — used for typed access if caller wants to inspect. */
export interface DataExportProfileSnapshot {
  userId: number;
  email: string;
  fullName?: string;
  phone?: string;
  emailVerified?: boolean;
  phoneVerified?: boolean;
  authProvider?: string;
  accountStatus?: string;
  createdAt?: string;
  lastLoginAt?: string;
  profilePictureUrl?: string;
  acceptedTosVersion?: number | null;
  acceptedTosAt?: string | null;
  acceptedPrivacyVersion?: number | null;
  acceptedPrivacyAt?: string | null;
}

export interface DataExportAppointmentSnapshot {
  appointmentId: number;
  companyName?: string;
  serviceName?: string;
  professionalName?: string;
  date?: string;
  startTime?: string;
  endTime?: string;
  status?: string;
  modality?: string;
  createdAt?: string;
}

export interface DataExportConsentSnapshot {
  consentRecordId: number;
  companyName?: string;
  action?: string;
  permissionType?: string;
  newValue?: boolean;
  channel?: string;
  consentVersion?: string;
  recordedAt?: string;
}

export interface DataExportRoleSnapshot {
  companyId: number;
  companyName?: string;
  role?: string;
  active?: boolean;
}

export interface DataExportDTO {
  exportedAt: string;
  profile: DataExportProfileSnapshot;
  appointments: DataExportAppointmentSnapshot[];
  consentRecords: DataExportConsentSnapshot[];
  roles: DataExportRoleSnapshot[];
}

export interface DeleteRequestResponseDTO {
  requestedAt: string;
  scheduledDeleteAt: string;
  message: string;
}

export const accountAPI = {
  /**
   * Art 14 — Export all personal data.
   * Returns JSON object that the caller can persist to disk via expo-file-system + expo-sharing.
   * Backend audit-logs DATA_EXPORTED on every call.
   */
  exportMyData(): Promise<DataExportDTO> {
    return httpClient.get<DataExportDTO>('/api/account/export-my-data').then((r) => r.data);
  },

  /**
   * Art 16 — Request account deletion (idempotent).
   * Backend sets deleteRequestedAt = now(); HardDeleteScheduler fires after 30-day grace.
   * Repeat calls return SAME scheduled date without resetting the clock.
   */
  requestAccountDeletion(): Promise<DeleteRequestResponseDTO> {
    return httpClient
      .post<DeleteRequestResponseDTO>('/api/account/delete-request')
      .then((r) => r.data);
  },

  /**
   * Art 16 — Cancel pending account deletion.
   * No-op (200 OK) if no deletion request is pending.
   */
  cancelAccountDeletion(): Promise<void> {
    return httpClient.post('/api/account/cancel-delete-request').then(() => undefined);
  },
};
