import { httpClient } from './httpClient';
import type {
  AppointmentDTO,
  PageResponseDTO,
  ClientResponseDTO,
  ClientUpdateDTO,
  BookSlotRequestDTO,
  ClientAgendaResponseDTO,
  PersonalEventResponseDTO,
  PersonalEventRequestDTO,
  FriendResponseDTO,
  FriendRequestResponseDTO,
  FriendRequestDTO,
  AcceptFriendRequestDTO,
  UpdateFriendPrivacyDTO,
  FriendSearchResultDTO,
  FriendInviteLinkDTO,
  FriendInviteResolveDTO,
  NewCoordinationSessionDTO,
  CoordSessionDTO,
  CoordinationGhostBlockResponseDTO,
  OvResponseDTO,
  GroupProposalViewDTO,
  FriendCalSlotDTO,
  CalendarColorSettingsDTO,
  CreditPackageSummaryDTO,
  ClientCreditPackageDTO,
  CreditTransactionDTO,
  FixedClassAvailableDTO,
  FixedClassEnrollmentDTO,
  FixedClassWaitlistDTO,
  JoinWaitlistRequestDTO,
  WaitlistEntryDTO,
  FamilyMemberResponseDTO,
  CreateFamilyMemberRequestDTO,
  UpdateFamilyMemberRequestDTO,
  IncomingFamilyRequestDTO,
  AcceptTutorRequestDTO,
  ModifyTutorAccessDTO,
} from '../../types/api';

export const clientAPI = {
  getProfile(): Promise<ClientResponseDTO> {
    return httpClient.get('/api/client/me').then((r) => r.data);
  },

  updateProfile(data: ClientUpdateDTO): Promise<ClientResponseDTO> {
    return httpClient.put('/api/client/me', data).then((r) => r.data);
  },

  getCalendarColorSettings(): Promise<CalendarColorSettingsDTO> {
    return httpClient.get('/api/client/calendar-color-settings').then((r) => r.data);
  },

  updateCalendarColorSettings(data: CalendarColorSettingsDTO): Promise<CalendarColorSettingsDTO> {
    return httpClient.put('/api/client/calendar-color-settings', data).then((r) => r.data);
  },

  /**
   * Obtiene los turnos del cliente autenticado.
   *
   * API-7 (IMPORTANT): `from` and `to` MUST be ISO datetime strings with time component,
   * e.g. "2026-04-07T00:00:00". The backend uses @DateTimeFormat(iso = DATE_TIME) which
   * requires LocalDateTime format — date-only strings like "2026-04-07" will cause HTTP 400.
   * Use `toISO(date)` from src/utils/dateUtils.ts to build these params.
   */
  getAppointments(params?: {
    from?: string;
    to?: string;
    page?: number;
    size?: number;
  }): Promise<PageResponseDTO<AppointmentDTO>> {
    const search = new URLSearchParams();
    if (params?.from) search.append('from', params.from);
    if (params?.to) search.append('to', params.to);
    if (params?.page != null) search.append('page', String(params.page));
    if (params?.size != null) search.append('size', String(params.size ?? 20));
    const query = search.toString();
    return httpClient
      .get<PageResponseDTO<AppointmentDTO>>(`/api/client/appointments${query ? `?${query}` : ''}`)
      .then((r) => r.data);
  },

  getAppointmentById(appointmentId: number): Promise<AppointmentDTO> {
    return httpClient
      .get<AppointmentDTO>(`/api/client/appointments/${appointmentId}`)
      .then((r) => r.data);
  },

  bookAppointmentBySlot(data: BookSlotRequestDTO): Promise<AppointmentDTO> {
    return httpClient
      .post<AppointmentDTO>('/api/client/appointments/book-by-slot', data)
      .then((r) => r.data);
  },

  bookAppointment(appointmentId: number): Promise<AppointmentDTO> {
    return httpClient
      .post<AppointmentDTO>(`/api/client/appointments/${appointmentId}/book`)
      .then((r) => r.data);
  },

  cancelAppointment(appointmentId: number, cancellationReason?: string): Promise<AppointmentDTO> {
    return httpClient
      .patch<AppointmentDTO>(`/api/client/appointments/${appointmentId}/cancel`, {
        cancellationReason,
      })
      .then((r) => r.data);
  },

  rescheduleAppointment(
    appointmentId: number,
    data: { startAt: string; endAt: string }
  ): Promise<AppointmentDTO> {
    return httpClient
      .patch<AppointmentDTO>(`/api/client/appointments/${appointmentId}/reschedule`, data)
      .then((r) => r.data);
  },

  getClientAgenda(startDate: string, endDate: string): Promise<ClientAgendaResponseDTO> {
    return httpClient
      .get<ClientAgendaResponseDTO>('/api/client/agenda', {
        params: { startDate, endDate },
      })
      .then((r) => r.data);
  },

  listPersonalEvents(startDate: string, endDate: string): Promise<PersonalEventResponseDTO[]> {
    return httpClient
      .get<PersonalEventResponseDTO[]>('/api/client/personal-events', {
        params: { startDate, endDate },
      })
      .then((r) => r.data);
  },

  getPersonalEvent(id: number): Promise<PersonalEventResponseDTO> {
    return httpClient
      .get<PersonalEventResponseDTO>(`/api/client/personal-events/${id}`)
      .then((r) => r.data);
  },

  createPersonalEvent(data: PersonalEventRequestDTO): Promise<PersonalEventResponseDTO> {
    return httpClient
      .post<PersonalEventResponseDTO>('/api/client/personal-events', data)
      .then((r) => r.data);
  },

  updatePersonalEvent(id: number, data: PersonalEventRequestDTO): Promise<PersonalEventResponseDTO> {
    return httpClient
      .put<PersonalEventResponseDTO>(`/api/client/personal-events/${id}`, data)
      .then((r) => r.data);
  },

  deletePersonalEvent(id: number): Promise<void> {
    return httpClient.delete(`/api/client/personal-events/${id}`).then(() => undefined);
  },

  // ── Amigos (Fase B) ───────────────────────────────────────────────────

  getFriends(): Promise<FriendResponseDTO[]> {
    return httpClient.get<FriendResponseDTO[]>('/api/friends').then((r) => r.data);
  },

  getIncomingFriendRequests(): Promise<FriendRequestResponseDTO[]> {
    return httpClient
      .get<FriendRequestResponseDTO[]>('/api/friends/requests/incoming')
      .then((r) => r.data);
  },

  getOutgoingFriendRequests(): Promise<FriendRequestResponseDTO[]> {
    return httpClient
      .get<FriendRequestResponseDTO[]>('/api/friends/requests/outgoing')
      .then((r) => r.data);
  },

  getPendingFriendRequestsCount(): Promise<number> {
    return httpClient.get<number>('/api/friends/requests/count').then((r) => r.data);
  },

  sendFriendRequest(data: FriendRequestDTO): Promise<void> {
    return httpClient.post('/api/friends/request', data).then(() => undefined);
  },

  acceptFriendRequest(friendshipId: number, data?: AcceptFriendRequestDTO): Promise<void> {
    return httpClient
      .post(`/api/friends/requests/${friendshipId}/accept`, data ?? {})
      .then(() => undefined);
  },

  rejectFriendRequest(friendshipId: number): Promise<void> {
    return httpClient
      .post(`/api/friends/requests/${friendshipId}/reject`)
      .then(() => undefined);
  },

  removeFriend(friendshipId: number): Promise<void> {
    return httpClient.delete(`/api/friends/${friendshipId}`).then(() => undefined);
  },

  blockFriend(friendshipId: number): Promise<void> {
    return httpClient.post(`/api/friends/${friendshipId}/block`).then(() => undefined);
  },

  updateFriendPrivacy(friendshipId: number, data: UpdateFriendPrivacyDTO): Promise<void> {
    return httpClient
      .patch(`/api/friends/${friendshipId}/privacy`, data)
      .then(() => undefined);
  },

  searchFriendUsers(query: string): Promise<FriendSearchResultDTO[]> {
    return httpClient
      .get<FriendSearchResultDTO[]>('/api/friends/search', { params: { q: query } })
      .then((r) => r.data);
  },

  generateFriendInviteLink(): Promise<FriendInviteLinkDTO> {
    return httpClient.post<FriendInviteLinkDTO>('/api/friends/invite-link').then((r) => r.data);
  },

  resolveInviteToken(token: string): Promise<FriendInviteResolveDTO> {
    const enc = encodeURIComponent(token);
    return httpClient.get<FriendInviteResolveDTO>(`/api/friends/invite/${enc}`).then((r) => r.data);
  },

  acceptInviteToken(token: string): Promise<void> {
    const enc = encodeURIComponent(token);
    return httpClient.post(`/api/friends/invite/${enc}/accept`).then(() => undefined);
  },

  // ── Coordinación (Fase C) ─────────────────────────────────────────────

  getFriendCalendarSlots(
    friendshipId: number,
    startDate: string,
    endDate: string
  ): Promise<FriendCalSlotDTO[]> {
    return httpClient
      .get<FriendCalSlotDTO[]>(`/api/friends/${friendshipId}/calendar`, {
        params: { startDate, endDate },
      })
      .then((r) => r.data);
  },

  createCoordinationSession(data: NewCoordinationSessionDTO): Promise<CoordSessionDTO> {
    return httpClient
      .post<CoordSessionDTO>('/api/coordination/sessions', data)
      .then((r) => r.data);
  },

  listCoordinationSessions(status?: string): Promise<CoordSessionDTO[]> {
    return httpClient
      .get<CoordSessionDTO[]>('/api/coordination/sessions', {
        params: status ? { status } : {},
      })
      .then((r) => r.data);
  },

  getCoordinationSession(sessionId: number, includeMyGhosts = false): Promise<CoordSessionDTO> {
    return httpClient
      .get<CoordSessionDTO>(`/api/coordination/sessions/${sessionId}`, {
        params: { includeMyGhosts },
      })
      .then((r) => r.data);
  },

  joinCoordinationSession(sessionId: number): Promise<void> {
    return httpClient.post(`/api/coordination/sessions/${sessionId}/join`).then(() => undefined);
  },

  declineCoordinationSession(sessionId: number): Promise<void> {
    return httpClient.post(`/api/coordination/sessions/${sessionId}/decline`).then(() => undefined);
  },

  cancelCoordinationSession(sessionId: number): Promise<void> {
    return httpClient.delete(`/api/coordination/sessions/${sessionId}`).then(() => undefined);
  },

  addCoordinationGhostBlock(
    sessionId: number,
    body: { date: string; startTime: string; endTime: string }
  ): Promise<CoordinationGhostBlockResponseDTO> {
    return httpClient
      .post<CoordinationGhostBlockResponseDTO>(
        `/api/coordination/sessions/${sessionId}/ghost-blocks`,
        body
      )
      .then((r) => r.data);
  },

  listCoordinationGhostBlocks(sessionId: number): Promise<CoordinationGhostBlockResponseDTO[]> {
    return httpClient
      .get<CoordinationGhostBlockResponseDTO[]>(`/api/coordination/sessions/${sessionId}/ghost-blocks`)
      .then((r) => r.data);
  },

  removeCoordinationGhostBlock(sessionId: number, blockId: number): Promise<void> {
    return httpClient
      .delete(`/api/coordination/sessions/${sessionId}/ghost-blocks/${blockId}`)
      .then(() => undefined);
  },

  getCoordinationOverlay(sessionId: number): Promise<OvResponseDTO> {
    return httpClient
      .get<OvResponseDTO>(`/api/coordination/sessions/${sessionId}/overlay`)
      .then((r) => r.data);
  },

  createCoordinationProposal(
    sessionId: number,
    body: { date: string; startTime: string; endTime: string; message?: string }
  ): Promise<GroupProposalViewDTO> {
    return httpClient
      .post<GroupProposalViewDTO>(`/api/coordination/sessions/${sessionId}/proposals`, body)
      .then((r) => r.data);
  },

  listCoordinationProposals(sessionId: number): Promise<GroupProposalViewDTO[]> {
    return httpClient
      .get<GroupProposalViewDTO[]>(`/api/coordination/sessions/${sessionId}/proposals`)
      .then((r) => r.data);
  },

  respondCoordinationProposal(
    proposalId: number,
    body: {
      response: 'ACCEPTED' | 'REJECTED' | 'MOVE_FLEXIBLE';
      flexibleEventId?: number;
      counterDate?: string;
      counterStartTime?: string;
      counterEndTime?: string;
      message?: string;
    }
  ): Promise<void> {
    return httpClient
      .post(`/api/coordination/proposals/${proposalId}/respond`, body)
      .then(() => undefined);
  },

  checkFavorite(entityType: 'COMPANY' | 'BRANCH' | 'PROFESSIONAL', entityId: number): Promise<boolean> {
    return httpClient
      .get<boolean>('/api/client/favorites/check', {
        params: { entityType, entityId },
      })
      .then((r) => Boolean(r.data));
  },

  addFavorite(entityType: 'COMPANY' | 'BRANCH' | 'PROFESSIONAL', entityId: number): Promise<unknown> {
    return httpClient
      .post('/api/client/favorites', { entityType, entityId })
      .then((r) => r.data);
  },

  removeFavorite(
    entityType: 'COMPANY' | 'BRANCH' | 'PROFESSIONAL',
    entityId: number
  ): Promise<void> {
    return httpClient
      .delete(`/api/client/favorites/${entityType}/${entityId}`)
      .then(() => undefined);
  },

  getAvailableCreditPackages(companyId: number): Promise<CreditPackageSummaryDTO[]> {
    return httpClient
      .get<CreditPackageSummaryDTO[]>(`/api/client/credits/packages/${companyId}`)
      .then((r) => r.data ?? []);
  },

  purchaseCreditPackage(
    companyId: number,
    body: { creditPackageId: number; autoRenew?: boolean }
  ): Promise<ClientCreditPackageDTO> {
    return httpClient
      .post<ClientCreditPackageDTO>(`/api/client/credits/purchase/${companyId}`, body)
      .then((r) => r.data);
  },

  getAllMyCreditPackages(): Promise<ClientCreditPackageDTO[]> {
    return httpClient
      .get<ClientCreditPackageDTO[]>('/api/client/credits/my')
      .then((r) => r.data ?? []);
  },

  getMyCreditPackagesByCompany(companyId: number): Promise<ClientCreditPackageDTO[]> {
    return httpClient
      .get<ClientCreditPackageDTO[]>(`/api/client/credits/my/${companyId}`)
      .then((r) => r.data ?? []);
  },

  getCreditTransactions(packageId: number): Promise<CreditTransactionDTO[]> {
    return httpClient
      .get<CreditTransactionDTO[]>(`/api/client/credits/my/${packageId}/transactions`)
      .then((r) => r.data ?? []);
  },

  canPayWithCredits(companyId: number, serviceId: number): Promise<boolean> {
    return httpClient
      .get<boolean>(`/api/client/credits/can-pay/${companyId}/${serviceId}`)
      .then((r) => Boolean(r.data));
  },

  getAvailableFixedClasses(companyId: number): Promise<FixedClassAvailableDTO[]> {
    return httpClient
      .get<FixedClassAvailableDTO[]>(`/api/client/fixed-classes/available/${companyId}`)
      .then((r) => r.data ?? []);
  },

  enrollFixedClass(body: {
    scheduleSetId: number;
    autoRenew?: boolean;
    isTrial?: boolean;
  }): Promise<FixedClassEnrollmentDTO> {
    return httpClient
      .post<FixedClassEnrollmentDTO>('/api/client/fixed-classes/enroll', body)
      .then((r) => r.data);
  },

  getMyFixedClassEnrollments(): Promise<FixedClassEnrollmentDTO[]> {
    return httpClient
      .get<FixedClassEnrollmentDTO[]>('/api/client/fixed-classes/my')
      .then((r) => r.data ?? []);
  },

  getMyFixedClassEnrollmentsByCompany(companyId: number): Promise<FixedClassEnrollmentDTO[]> {
    return httpClient
      .get<FixedClassEnrollmentDTO[]>(`/api/client/fixed-classes/my/${companyId}`)
      .then((r) => r.data ?? []);
  },

  cancelFixedClassEnrollment(enrollmentId: number): Promise<void> {
    return httpClient
      .delete(`/api/client/fixed-classes/my/${enrollmentId}`)
      .then(() => undefined);
  },

  joinFixedClassWaitlist(body: { scheduleSetId: number; desiredPeriodStart?: string }): Promise<unknown> {
    return httpClient
      .post('/api/client/fixed-classes/waitlist', body)
      .then((r) => r.data);
  },

  getMyFixedClassWaitlists(): Promise<FixedClassWaitlistDTO[]> {
    return httpClient
      .get<FixedClassWaitlistDTO[]>('/api/client/fixed-classes/waitlist')
      .then((r) => r.data ?? []);
  },

  leaveFixedClassWaitlist(waitlistId: number): Promise<void> {
    return httpClient
      .delete(`/api/client/fixed-classes/waitlist/${waitlistId}`)
      .then(() => undefined);
  },

  /** Waitlist general de turnos (no confundir con fixed-classes/waitlist) */
  joinWaitlist(body: JoinWaitlistRequestDTO): Promise<WaitlistEntryDTO> {
    return httpClient.post<WaitlistEntryDTO>('/api/waitlist', body).then((r) => r.data);
  },

  getMyWaitlists(): Promise<WaitlistEntryDTO[]> {
    return httpClient.get<WaitlistEntryDTO[]>('/api/waitlist/my').then((r) => r.data ?? []);
  },

  acceptWaitlistOffer(waitlistId: number): Promise<void> {
    return httpClient.post(`/api/waitlist/${waitlistId}/accept`).then(() => undefined);
  },

  rejectWaitlistOffer(waitlistId: number): Promise<void> {
    return httpClient.post(`/api/waitlist/${waitlistId}/reject`).then(() => undefined);
  },

  cancelWaitlist(waitlistId: number): Promise<void> {
    return httpClient.delete(`/api/waitlist/${waitlistId}`).then(() => undefined);
  },

  getFamilyMembers(): Promise<FamilyMemberResponseDTO[]> {
    return httpClient.get<FamilyMemberResponseDTO[]>('/api/family-members').then((r) => r.data ?? []);
  },

  createFamilyMember(body: CreateFamilyMemberRequestDTO): Promise<FamilyMemberResponseDTO> {
    return httpClient.post<FamilyMemberResponseDTO>('/api/family-members', body).then((r) => r.data);
  },

  updateFamilyMember(
    familyMemberId: number,
    body: UpdateFamilyMemberRequestDTO
  ): Promise<FamilyMemberResponseDTO> {
    return httpClient
      .put<FamilyMemberResponseDTO>(`/api/family-members/${familyMemberId}`, body)
      .then((r) => r.data);
  },

  deleteFamilyMember(familyMemberId: number): Promise<void> {
    return httpClient.delete(`/api/family-members/${familyMemberId}`).then(() => undefined);
  },

  getFamilyMemberAppointments(
    familyMemberId: number,
    startDate: string,
    endDate: string
  ): Promise<AppointmentDTO[]> {
    return httpClient
      .get<AppointmentDTO[]>(`/api/family-members/${familyMemberId}/appointments`, {
        params: { startDate, endDate },
      })
      .then((r) => r.data ?? []);
  },

  addFamilyTutor(familyMemberId: number, tutorUserId: number): Promise<void> {
    return httpClient
      .post(`/api/family-members/${familyMemberId}/tutors`, { tutorUserId })
      .then(() => undefined);
  },

  getIncomingFamilyRequests(): Promise<IncomingFamilyRequestDTO[]> {
    return httpClient
      .get<IncomingFamilyRequestDTO[]>('/api/family-members/incoming-requests')
      .then((r) => r.data ?? []);
  },

  getPendingIncomingFamilyRequestsCount(): Promise<number> {
    return httpClient
      .get<number>('/api/family-members/incoming-requests/count')
      .then((r) => Number(r.data ?? 0));
  },

  acceptFamilyTutorRequest(
    tutorRelationId: number,
    body?: AcceptTutorRequestDTO
  ): Promise<void> {
    return httpClient
      .post(`/api/family-members/incoming-requests/${tutorRelationId}/accept`, body ?? {})
      .then(() => undefined);
  },

  rejectFamilyTutorRequest(tutorRelationId: number): Promise<void> {
    return httpClient
      .post(`/api/family-members/incoming-requests/${tutorRelationId}/reject`)
      .then(() => undefined);
  },

  revokeFamilyTutorAccess(tutorRelationId: number): Promise<void> {
    return httpClient
      .post(`/api/family-members/incoming-requests/${tutorRelationId}/revoke`)
      .then(() => undefined);
  },

  modifyFamilyTutorAccess(
    tutorRelationId: number,
    body: ModifyTutorAccessDTO
  ): Promise<void> {
    return httpClient
      .patch(`/api/family-members/incoming-requests/${tutorRelationId}/access`, body)
      .then(() => undefined);
  },

  // ── Account management ────────────────────────────────────────────────

  changeAccountEmail(data: { currentPassword: string; newEmail: string }): Promise<void> {
    return httpClient.put('/api/client/account/email', data).then(() => undefined);
  },

  changeAccountPassword(data: {
    currentPassword: string;
    newPassword: string;
    newPasswordConfirmation: string;
  }): Promise<void> {
    return httpClient.put('/api/client/account/password', data).then(() => undefined);
  },

  deactivateAccount(data: { currentPassword: string }): Promise<void> {
    return httpClient.post('/api/client/account/deactivate', data).then(() => undefined);
  },

  // ── Feedback eligibility ──────────────────────────────────────────────

  /**
   * Verifica si el cliente autenticado debe ver el modal de feedback in-app.
   * El servidor valida: turno COMPLETED en últimas 24h sin calificar + no calificó en 7 días.
   */
  checkFeedbackEligibility(): Promise<{ eligible: boolean }> {
    return httpClient.get('/api/client/feedback/prompt-eligible');
  },

  /**
   * Envía una calificación de turno desde el modal in-app.
   */
  createRating(payload: {
    appointmentId: number;
    serviceRating: number;
    professionalRating?: number;
    reviewText?: string;
    source: 'IN_APP_MODAL' | 'MANUAL' | 'PUSH_PROMPTED';
  }): Promise<void> {
    return httpClient.post('/api/ratings', payload).then(() => undefined);
  },
};
