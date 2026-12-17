import { httpClient } from './httpClient';
import type {
  AppointmentDTO,
  ClientNoteDTO,
  CompanyNotePolicyDTO,
  PageResponseDTO,
  MarkAppointmentPaymentRequestDTO,
  QuickBlockRequestDTO,
  QuickBlockResponseDTO,
  TodayBriefingDTO,
  BriefingPreferencesDTO,
  ProfessionalProfileDTO,
} from '../../types/api';

export const professionalAPI = {
  // ── Profile ──────────────────────────────────────────────
  // R-MOBILE-M2: Returns ProfessionalProfile.id — differs from ClientProfile.id
  // stored in AuthContext.user.profileId. Use this id for ratings and pro-specific endpoints.
  getMyProfile(): Promise<ProfessionalProfileDTO> {
    return httpClient
      .get<ProfessionalProfileDTO>('/api/professional/me')
      .then((r) => r.data);
  },

  getAppointments(params: {
    startDate?: string;
    endDate?: string;
    status?: string;
    page?: number;
    size?: number;
  }): Promise<PageResponseDTO<AppointmentDTO>> {
    const search = new URLSearchParams();
    if (params.startDate) search.append('startDate', params.startDate);
    if (params.endDate) search.append('endDate', params.endDate);
    if (params.status) search.append('status', params.status);
    if (params.page != null) search.append('page', String(params.page));
    if (params.size != null) search.append('size', String(params.size ?? 50));
    const query = search.toString();
    return httpClient
      .get<PageResponseDTO<AppointmentDTO>>(
        `/api/professional/appointments${query ? `?${query}` : ''}`
      )
      .then((r) => r.data);
  },

  getAppointmentById(appointmentId: number): Promise<AppointmentDTO> {
    return httpClient
      .get<AppointmentDTO>(`/api/professional/appointments/${appointmentId}`)
      .then((r) => r.data);
  },

  confirmAppointment(id: number): Promise<AppointmentDTO> {
    return httpClient.patch<AppointmentDTO>(`/api/professional/appointments/${id}/confirm`).then((r) => r.data);
  },

  cancelAppointment(id: number, cancellationReason?: string): Promise<AppointmentDTO> {
    return httpClient
      .patch<AppointmentDTO>(`/api/professional/appointments/${id}/cancel`, {
        cancellationReason,
      })
      .then((r) => r.data);
  },

  markNoShow(id: number, body?: { justified?: boolean; note?: string }): Promise<AppointmentDTO> {
    return httpClient
      .patch<AppointmentDTO>(`/api/professional/appointments/${id}/no-show`, body ?? {})
      .then((r) => r.data);
  },

  markAttended(id: number): Promise<AppointmentDTO> {
    return httpClient
      .patch<AppointmentDTO>(`/api/professional/appointments/${id}/mark-attended`)
      .then((r) => r.data);
  },

  updatePayment(id: number, dto: MarkAppointmentPaymentRequestDTO): Promise<AppointmentDTO> {
    return httpClient
      .patch<AppointmentDTO>(`/api/professional/appointments/${id}/payment`, dto)
      .then((r) => r.data);
  },

  // ── F2-2: Client Notes ──────────────────────────

  getClientNotes(clientId: number, companyId: number): Promise<ClientNoteDTO[]> {
    return httpClient
      .get<ClientNoteDTO[]>(`/api/professional/notes/client/${clientId}?companyId=${companyId}`)
      .then((r) => r.data);
  },

  getNotePolicy(companyId: number): Promise<CompanyNotePolicyDTO> {
    return httpClient
      .get<CompanyNotePolicyDTO>(`/api/professional/companies/${companyId}/note-policy`)
      .then((r) => r.data);
  },

  // ── F2-3: Quick Schedule Blocks ──────────────────────────

  listQuickBlocks(companyId: number): Promise<QuickBlockResponseDTO[]> {
    return httpClient
      .get<QuickBlockResponseDTO[]>(`/api/professional/schedule/blocks?companyId=${companyId}`)
      .then((r) => r.data);
  },

  createQuickBlock(dto: QuickBlockRequestDTO): Promise<QuickBlockResponseDTO> {
    return httpClient
      .post<QuickBlockResponseDTO>('/api/professional/schedule/blocks', dto)
      .then((r) => r.data);
  },

  cancelQuickBlock(id: number, companyId: number): Promise<void> {
    return httpClient
      .delete(`/api/professional/schedule/blocks/${id}?companyId=${companyId}`)
      .then(() => {});
  },

  // ── F2-4: Daily Briefing ──────────────────────────

  getTodayBriefing(companyId: number, date?: string): Promise<TodayBriefingDTO> {
    const params = new URLSearchParams({ companyId: String(companyId) });
    if (date) params.append('date', date);
    return httpClient
      .get<TodayBriefingDTO>(`/api/professional/briefing?${params.toString()}`)
      .then((r) => r.data);
  },

  getBriefingPreferences(): Promise<BriefingPreferencesDTO> {
    return httpClient
      .get<BriefingPreferencesDTO>('/api/professional/briefing/preferences')
      .then((r) => r.data);
  },

  updateBriefingPreferences(enabled: boolean): Promise<BriefingPreferencesDTO> {
    return httpClient
      .put<BriefingPreferencesDTO>('/api/professional/briefing/preferences', {
        dailyBriefingEmailEnabled: enabled,
      })
      .then((r) => r.data);
  },
};
