export interface LoginRequest {
  email: string;
  password: string;
}

export interface LoginResponse {
  token: string;
  refreshToken: string;
  userId: number;
  email: string;
  role: string;
  profileId: number;
  /** Backend does not currently return these — fetched separately from /api/client/me */
  firstName?: string;
  lastName?: string;
  /** Future: backend may add fullName to LoginResponseDTO */
  fullName?: string;
  /** Error message returned on failed login */
  error?: string;
  /**
   * Backend-populated on first-login post-verify (web redirect hint).
   * CONSUMER → "/consumer/home", OWNER+plan → "/owner/checkout?plan=X", OWNER sin plan → "/owner/setup-company?trial=30d".
   * Mobile ignores this field — routing is handled natively via Expo Router in applyLoginResponse().
   * Included for type parity with backend LoginResponseDTO (commit 2b52d5b).
   */
  redirectAfterLogin?: string | null;
}

export interface RegisterRequest {
  email: string;
  password: string;
  fullName: string;
  phone: string;
  role: 'CLIENT' | 'PROFESSIONAL';
}

/** Respuesta de registro — backend retorna RegisterResponseDTO (sin token ni refreshToken) */
export interface RegisterResponse {
  userId: number;
  email: string;
  role: string;
  profileId: number;
  createdAt?: string;
  emailSent?: boolean;
  message?: string;
}

export interface RefreshTokenRequest {
  refreshToken: string;
}

/**
 * Request para autenticación via Google OAuth.
 * Backend (GoogleAuthRequestDTO) solo acepta `idToken`. NO enviar `role`.
 */
export interface GoogleAuthRequest {
  idToken: string;
}

export interface UserRolesResponse {
  isOwner: boolean;
  isProfessional: boolean;
  isSupervisor: boolean;
  companies: CompanyRole[];
}

export interface CompanyRole {
  companyId: number;
  companyName: string;
  role: 'OWNER' | 'SUPERVISOR' | 'PROFESSIONAL';
  branchId?: number;
  branchName?: string;
  scheduleOnly?: boolean;
}

/** Respuesta de appointment del backend (GET /api/client/appointments, etc.) */
export interface AppointmentDTO {
  id: number;
  professionalId?: number;
  professionalName?: string;
  clientId?: number;
  clientName?: string;
  clientIds?: number[];
  clientNames?: string[];
  serviceId?: number;
  serviceName?: string;
  companyId?: number;
  companyName?: string;
  branchId?: number;
  branchName?: string;
  roomId?: number;
  roomName?: string;
  date?: string;
  startTime?: string;
  endTime?: string;
  startAt?: string;
  endAt?: string;
  status: string;
  modality?: string;
  /**
   * WAVE-B7 fix CAT08-06 (audit 2026-04-25): URL for virtual sessions (Zoom, Meet, etc).
   * Mirror of backend AppointmentResponseDTO.streamingUrl (line 81). Null for in-person.
   */
  streamingUrl?: string | null;
  isPaid?: boolean;
  manualPaymentMethod?: string;
  paidAmount?: number;
  changesCount?: number;
  maxChangesBeforeStrike?: number;
  minHoursBeforeCancel?: number;
  cancellationReason?: string;
  fixedClassEnrollmentId?: number | null;
  creditTransactionId?: number | null;
  /** Push Step 1: true si el cliente confirmó asistencia via push notification */
  clientAttendanceConfirmed?: boolean | null;
  /** Timestamp en que el cliente confirmó asistencia */
  clientAttendanceConfirmedAt?: string | null;
  /** Phone number of the client (populated for OWNER/PROFESSIONAL roles only) */
  clientPhone?: string | null;
}

// ── Push Notifications ────────────────────────────────────────────────────

/** Request para registrar o eliminar un device token */
export interface DeviceTokenRequestDTO {
  /** Expo Push Token en formato "ExponentPushToken[...]" */
  token: string;
  /** Plataforma: ANDROID, IOS, WEB */
  platform?: 'ANDROID' | 'IOS' | 'WEB';
  /**
   * WAVE B8 fix M14-07: stable per-installation device identifier.
   * Sent so backend can deduplicate by (user, device) instead of (user, token),
   * preventing duplicate pushes when the Expo Push Token rotates on the same physical
   * device. Backend should ignore the field if it doesn't recognize it (forward-compat).
   * Source: `deviceIdentity.getDeviceId()` (vendor ID on iOS, ANDROID_ID on Android,
   * UUID fallback persisted in SecureStore).
   */
  deviceId?: string;
}

/**
 * Datos que llegan en el payload de la push notification.
 * El backend siempre incluye `type` y `notificationId`.
 * Para APPOINTMENT_REMINDER también incluye `action` y `appointmentId`.
 */
export interface PushNotificationData {
  type: string;
  notificationId?: number;
  actionUrl?: string;
  action?: 'CONFIRM_ATTENDANCE';
  appointmentId?: number;
  [key: string]: unknown;
}

/** Evento en GET /api/client/agenda */
export interface ClientAgendaEventDTO {
  id: number;
  title: string;
  date: string;
  startTime: string;
  endTime: string;
  type: 'APPOINTMENT' | 'CUSTOM_EVENT';
  priority?: string;
  location?: string;
  notes?: string;
  fixedClassEnrollmentId?: number | null;
  creditTransactionId?: number | null;
  /** Solo APPOINTMENT: nombre del negocio/empresa. */
  companyName?: string | null;
}

export interface ClientAgendaResponseDTO {
  events: ClientAgendaEventDTO[];
}

/** PO §26 — mismos campos que backend CalendarColorSettingsDTO */
export interface CalendarColorSettingsDTO {
  unifyBusiness?: boolean;
  appointment?: string;
  fixedClass?: string;
  membership?: string;
  personalFixed?: string;
  personalFlexible?: string;
}

export type PersonalEventPriority = 'FIXED' | 'FLEXIBLE';
export type PersonalEventRecurrence = 'NONE' | 'DAILY' | 'WEEKLY' | 'MONTHLY';

export interface PersonalEventResponseDTO {
  id: number;
  title: string;
  date: string;
  startTime: string;
  endTime: string;
  priority: PersonalEventPriority;
  recurrence: PersonalEventRecurrence;
  recurrenceEndDate?: string | null;
  location?: string | null;
  locationPlaceId?: string | null;
  locationLat?: number | null;
  locationLng?: number | null;
  reminderEnabled?: boolean;
  reminderMinutesBefore?: number | null;
  notes?: string | null;
  createdAt?: string;
  updatedAt?: string;
}

export interface PersonalEventRequestDTO {
  title?: string | null;
  date: string;
  startTime: string;
  endTime: string;
  priority: PersonalEventPriority;
  recurrence: PersonalEventRecurrence;
  recurrenceEndDate?: string | null;
  location?: string | null;
  locationPlaceId?: string | null;
  locationLat?: number | null;
  locationLng?: number | null;
  reminderEnabled?: boolean;
  reminderMinutesBefore?: number | null;
  notes?: string | null;
}

export interface PageResponseDTO<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  hasNext: boolean;
  hasPrevious: boolean;
}

export interface ClientResponseDTO {
  id: number;
  fullName: string;
  phone?: string;
  avatarUrl?: string;
  birthDate?: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface ClientUpdateDTO {
  fullName?: string;
  phone?: string;
  birthDate?: string;
}

export interface BookSlotRequestDTO {
  serviceId: number;
  branchId: number;
  professionalId?: number;
  date: string;
  time: string;
  bookedForFamilyMemberId?: number;
  paymentMethod?: string;
}

export type SearchResultType = 'COMPANY' | 'BRANCH' | 'PROFESSIONAL';

export interface SearchResultDTO {
  type: SearchResultType;
  id: number;
  name: string;
  subtitle?: string;
  address?: string;
  rating?: number;
  reviewCount?: number;
  tags?: string[];
  distance?: number;
  availability?: string;
  professionalsCount?: number;
  branchesCount?: number;
  imageUrl?: string;
  companyId?: number;
  presentationMode?: string;
}

export interface SearchFacetsDTO {
  companies?: number;
  branches?: number;
  professionals?: number;
}

export interface UnifiedSearchResponseDTO {
  results: SearchResultDTO[];
  totalResults: number;
  facets?: SearchFacetsDTO;
  query?: string;
  executionTimeMs?: number;
}

/** Sucursal (GET /api/branches/{id}) */
export interface BranchPublicDTO {
  id: number;
  name: string;
  address?: string;
  country?: string;
  state?: string;
  city?: string;
  phone?: string;
  isVirtual?: boolean;
  timezone?: string;
  isActive?: boolean;
  company?: { id: number; name: string };
}

/** Servicio en muro (GET /api/branches/{id}/services) */
export interface ServiceWallDTO {
  id: number;
  name: string;
  description?: string;
  durationMinutes: number;
  maxCapacity?: number;
  price?: number;
  currency?: string;
  // D4: MercadoPago deposit — present when company has MP connected + deposit configured
  companyId?: number;
  depositRequired?: boolean;
  depositAmount?: number;
  // E-004 Opción B (2026-04-20): mirror backend ServiceWallDTO.java — isMostRequested drives "Más pedido" badge, creditCost for package systems
  isMostRequested: boolean;
  creditCost: number | null;
}

/** Profesional disponible en un slot */
export interface AvailableProfessionalDTO {
  id: number;
  fullName?: string;
  bio?: string;
  profilePictureUrl?: string;
}

/** Slot de disponibilidad (agregado por fecha/hora) */
export interface AvailabilitySlotDTO {
  date: string;
  time: string;
  durationMinutes: number;
  availableCount?: number;
  isAggregated?: boolean;
  availableProfessionals?: AvailableProfessionalDTO[];
}

export interface BranchServiceAvailabilityDTO {
  slots: AvailabilitySlotDTO[];
}

/** Profesional en muro público de empresa */
export interface ProfessionalWallDTO {
  id: number;
  displayName?: string;
  bioSnippet?: string;
  avatarUrl?: string;
  serviceNames?: string[];
}

export interface CompanyFAQPublicDTO {
  id: number;
  question?: string;
  answer?: string;
  viewCount?: number;
  displayOrder?: number;
}

export interface PresetFAQPublicDTO {
  presetKey?: string;
  question?: string;
  answer?: string;
  viewCount?: number;
}

/** Detalle público completo (GET /api/public/companies/{id}) */
export interface CompanyPublicDTO {
  id: number;
  name: string;
  description?: string;
  category?: string;
  /** Legacy / búsqueda */
  logoUrl?: string;
  address?: string;
  phone?: string;
  email?: string;
  website?: string;
  averageRating?: number;
  totalRatings?: number;
  legalName?: string;
  isActive?: boolean;
  branches?: BranchPublicDTO[];
  profilePictureUrl?: string;
  coverPictureUrl?: string;
  websiteUrl?: string;
  contactEmail?: string;
  team?: ProfessionalWallDTO[];
  services?: ServiceWallDTO[];
  totalProfessionals?: number;
  followerCount?: number;
  isTemporarilyClosed?: boolean;
  closureMessage?: string;
  reopensAt?: string;
  defaultBranchId?: number;
  defaultBranchName?: string;
  minProfessionalsRequired?: number;
  faqs?: CompanyFAQPublicDTO[];
  presetFaqs?: PresetFAQPublicDTO[];
  chatEnabled?: boolean;
}

/** Resumen público de ratings por sucursal (batch) */
export interface BranchRatingSummaryDTO {
  branchAverage?: number | null;
  totalCount?: number;
  hasEnoughRatings?: boolean;
}

/** Resumen público de ratings de un profesional */
export interface ProfessionalRatingSummaryDTO {
  professionalAverage?: number | null;
  totalCount?: number;
  hasEnoughRatings?: boolean;
}

export interface BranchDTO {
  id: number;
  name: string;
  address?: string;
  phone?: string;
  companyId: number;
  companyName: string;
}

export interface ServiceDTO {
  id: number;
  name: string;
  description?: string;
  durationMinutes: number;
  price?: number;
  category?: string;
}

export interface AvailableSlotDTO {
  date: string;
  startTime: string;
  endTime: string;
  professionalId: number;
  professionalName: string;
  roomId?: number;
  roomName?: string;
  appointmentId?: number;
  allowEmergencyBooking?: boolean;
  emergencySurcharge?: number;
  emergencyAutoApprove?: boolean;
  allowMembership?: boolean;
  allowFixedClass?: boolean;
  fixedClassMonthlyPrice?: number;
}

export interface NotificationDTO {
  id: number;
  type: string;
  title: string;
  message: string;
  isRead?: boolean;
  readAt?: string;
  actionRequired?: boolean;
  actionUrl?: string;
  createdAt: string;
  expiresAt?: string;
  expired?: boolean;
  data?: Record<string, unknown>;
}

export interface UnreadCountDTO {
  count: number;
}

/** Paquete de créditos disponible para comprar (empresa) */
export interface CreditPackageSummaryDTO {
  id: number;
  name?: string;
  description?: string;
  totalCredits?: number;
  price?: number;
  currency?: string;
  validityDays?: number;
  coveredServicesCount?: number;
}

/**
 * Paquete de créditos del cliente.
 * Matches backend ClientCreditPackageResponseDTO exactly.
 * Note: companyName is NOT returned by the backend — use companyId for navigation.
 * Date field is expirationDate (LocalDate → "yyyy-MM-dd"), NOT expiresAt.
 */
export interface ClientCreditPackageDTO {
  id: number;
  clientId?: number;
  clientName?: string;
  companyId?: number;
  creditPackageId?: number;
  creditPackageName?: string;
  totalCredits?: number;
  usedCredits?: number;
  remainingCredits?: number;
  purchaseDate?: string;
  expirationDate?: string;
  isPaid?: boolean;
  isActive?: boolean;
  autoRenew?: boolean;
  isExpired?: boolean;
  isUsable?: boolean;
  createdAt?: string;
}

export type CreditTransactionType =
  | 'USAGE'
  | 'PURCHASE'
  | 'REFUND'
  | 'EXPIRATION'
  | 'ADJUSTMENT';

export interface CreditTransactionDTO {
  id: number;
  clientCreditPackageId?: number;
  type?: CreditTransactionType;
  creditsAmount?: number;
  balanceAfter?: number;
  appointmentId?: number;
  description?: string;
  createdAt?: string;
}

export type FixedClassEnrollmentStatus =
  | 'ACTIVE'
  | 'PENDING_PAYMENT'
  | 'CANCELLED'
  | 'EXPIRED';

export interface FixedClassEnrollmentDTO {
  id: number;
  clientId?: number;
  clientName?: string;
  companyId?: number;
  scheduleSetId?: number;
  scheduleSetName?: string;
  periodStart?: string;
  periodEnd?: string;
  status?: FixedClassEnrollmentStatus;
  isPaid?: boolean;
  autoRenew?: boolean;
  paidAmount?: number;
  currency?: string;
  sessionsInPeriod?: number;
  sessionsRemaining?: number;
  createdAt?: string;
}

export interface FixedClassAvailableDTO {
  scheduleSetId: number;
  scheduleSetName?: string;
  description?: string;
  companyId?: number;
  professionalName?: string;
  fixedClassMonthlyPrice?: number;
  fixedClassCurrency?: string;
  fixedClassTrialEnabled?: boolean;
}

export interface FixedClassWaitlistDTO {
  id: number;
  userId?: number;
  clientName?: string;
  scheduleSetId?: number;
  scheduleSetName?: string;
  desiredPeriodStart?: string;
  isActive?: boolean;
  notifiedAt?: string;
  createdAt?: string;
}

/** Lista de espera de turnos (POST /api/waitlist, GET /api/waitlist/my) */
export type AppointmentWaitlistType = 'NEW_SLOT' | 'CANCELLATION';

export interface JoinWaitlistRequestDTO {
  serviceId: number;
  professionalId?: number | null;
  waitlistType?: AppointmentWaitlistType;
  currentAppointmentId?: number | null;
  desiredDateBefore?: string | null;
}

export interface WaitlistEntryDTO {
  id: number;
  userId?: number;
  userFullName?: string;
  companyId?: number;
  companyName?: string;
  serviceId?: number;
  serviceName?: string;
  professionalId?: number | null;
  professionalName?: string | null;
  waitlistType?: AppointmentWaitlistType;
  currentAppointmentId?: number | null;
  desiredDateBefore?: string | null;
  isActive?: boolean;
  offeredAppointmentId?: number | null;
  notifiedAt?: string | null;
  createdAt?: string;
}

/** Subconjunto útil para UI de oferta (mismo payload que entrada con notifiedAt) */
export type WaitlistOfferDTO = Pick<
  WaitlistEntryDTO,
  'id' | 'notifiedAt' | 'offeredAppointmentId' | 'serviceName' | 'companyName'
>;

/** /api/family-members */
export type FamilyRelationshipStatus =
  | 'DIRECT'
  | 'PENDING'
  | 'ACCEPTED'
  | 'REJECTED'
  | 'REVOKED';

export type FamilyRelationship = string;

export interface FamilyMemberResponseDTO {
  id: number;
  name?: string | null;
  surname?: string | null;
  fullName?: string | null;
  email?: string | null;
  phone?: string | null;
  birthdate?: string | null;
  relationship?: FamilyRelationship | null;
  isMinor?: boolean | null;
  hasLinkedAccount?: boolean | null;
  linkedUserEmail?: string | null;
  isDependent?: boolean | null;
  isPrivate?: boolean | null;
  status?: FamilyRelationshipStatus | null;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface CreateFamilyMemberRequestDTO {
  name?: string | null;
  surname?: string | null;
  email?: string | null;
  phone?: string | null;
  birthdate?: string | null;
  relationship?: FamilyRelationship | null;
  isMinor?: boolean | null;
  isDependent?: boolean;
}

export interface UpdateFamilyMemberRequestDTO {
  name?: string | null;
  surname?: string | null;
  email?: string | null;
  phone?: string | null;
  birthdate?: string | null;
  relationship?: FamilyRelationship | null;
  isMinor?: boolean | null;
  isDependent?: boolean | null;
}

export interface IncomingFamilyRequestDTO {
  tutorRelationId: number;
  familyMemberId: number;
  registeredName?: string | null;
  relationship?: FamilyRelationship | null;
  isMinor?: boolean | null;
  tutorId: number;
  tutorName?: string | null;
  tutorEmail?: string | null;
  isDependent?: boolean | null;
  grantedManagement?: boolean | null;
  isPrivate?: boolean | null;
  status: FamilyRelationshipStatus;
  requestedAt?: string | null;
  respondedAt?: string | null;
}

export interface AcceptTutorRequestDTO {
  allowManagement: boolean;
  privateMode: boolean;
}

export interface ModifyTutorAccessDTO {
  allowManagement?: boolean | null;
  privateMode?: boolean | null;
}

export interface MarkAppointmentPaymentRequestDTO {
  paid: boolean;
  paymentMethod?: string;
  amount?: number;
}

export interface ChatRoomDTO {
  id: number;
  name: string;
  lastMessage?: string;
  lastMessageAt?: string;
  unreadCount: number;
  participants: ChatParticipantDTO[];
}

export interface ChatParticipantDTO {
  userId: number;
  name: string;
  role: string;
}

export interface ChatMessageDTO {
  id: number;
  roomId: number;
  senderId: number;
  senderName: string;
  content: string;
  createdAt: string;
  deleted: boolean;
}


// ── Amigos (Fase B) ─────────────────────────────────────────────────────

export type FriendshipPrivacyLevel = 'FREE_BUSY' | 'PRIORITY_ONLY' | 'FULL';

export interface FriendRequestDTO {
  targetUserId?: number;
  email?: string;
}

export interface AcceptFriendRequestDTO {
  privacyLevel?: FriendshipPrivacyLevel;
}

export interface UpdateFriendPrivacyDTO {
  privacyLevel: FriendshipPrivacyLevel;
}

export interface FriendResponseDTO {
  friendshipId: number;
  friendUserId: number;
  friendName: string;
  friendEmail: string;
  friendAvatarUrl?: string | null;
  myPrivacyLevel: FriendshipPrivacyLevel;
  theirPrivacyLevel: FriendshipPrivacyLevel;
  acceptedAt?: string | null;
}

export interface FriendRequestResponseDTO {
  friendshipId: number;
  otherUserId: number;
  otherUserName: string;
  otherUserEmail: string;
  direction: string;
  createdAt: string;
}

export interface FriendSearchResultDTO {
  userId: number;
  fullName: string;
  avatarUrl?: string | null;
  isFriend: boolean;
  hasPendingRequest: boolean;
}

export interface FriendInviteLinkDTO {
  token: string;
  url: string;
  expiresAt: string;
}

export interface FriendInviteResolveDTO {
  creatorName?: string | null;
  creatorId?: number | null;
  valid: boolean;
  reason?: string | null;
}

// ── Coordinación "Buscar hueco" (Fase C) ─────────────────────────────────

export interface NewCoordinationSessionDTO {
  friendUserIds: number[];
  dateRangeStart: string;
  dateRangeEnd: string;
  title?: string;
}

export interface CoordParticipantDTO {
  userId: number;
  userName: string;
  status: string;
  joinedAt?: string | null;
}

export interface CoordinationGhostBlockResponseDTO {
  id: number;
  date: string;
  startTime: string;
  endTime: string;
}

export interface CoordSessionDTO {
  id: number;
  creatorId: number;
  creatorName: string;
  title?: string | null;
  status: string;
  dateRangeStart: string;
  dateRangeEnd: string;
  expiresAt: string;
  createdAt: string;
  participants: CoordParticipantDTO[];
  myGhostBlocks?: CoordinationGhostBlockResponseDTO[];
}

export interface SlConflictDTO {
  userId: number;
  priority: string;
}

export interface OvSlotDTO {
  startTime: string;
  endTime: string;
  status: string;
  conflictCount: number;
  conflicts: SlConflictDTO[];
}

export interface OvDayDTO {
  date: string;
  slots: OvSlotDTO[];
}

export interface OvResponseDTO {
  days: OvDayDTO[];
}

export interface ProposalVoteViewDTO {
  userId: number;
  userName: string;
  response?: string | null;
}

export interface GroupProposalViewDTO {
  id: number;
  proposedById: number;
  proposedByName: string;
  date: string;
  startTime: string;
  endTime: string;
  message?: string | null;
  status: string;
  responses: ProposalVoteViewDTO[];
  createdAt: string;
}

export interface FriendCalSlotDTO {
  date: string;
  startTime: string;
  endTime: string;
  busy: boolean;
  priority?: string | null;
  title?: string | null;
  location?: string | null;
}

// ── F2-2: Professional Client Notes ──────────────────────────

export type NoteType = 'STICKY' | 'SESSION';

export interface ClientNoteDTO {
  id: number;
  clientId: number;
  clientName: string;
  appointmentId?: number | null;
  content: string;
  noteType: NoteType;
  confidential: boolean;
  createdAt: string;
  updatedAt?: string | null;
}

export interface CompanyNotePolicyDTO {
  companyId: number;
  ownerCanReadNotes: boolean;
  visibilityLabel: string;
}

// ── F2-3: Quick Schedule Blocks ──────────────────────────

export interface QuickBlockResponseDTO {
  id: number;
  date: string;       // 'yyyy-MM-dd'
  startTime: string;  // 'HH:mm' or 'HH:mm:ss'
  endTime: string;    // 'HH:mm' or 'HH:mm:ss'
  reason?: string | null;
  professionalId?: number;
  companyId: number;
}

export interface QuickBlockRequestDTO {
  date: string;       // 'yyyy-MM-dd'
  startTime: string;  // 'HH:mm:ss'
  endTime: string;    // 'HH:mm:ss'
  reason?: string | null;
  companyId: number;
}

// ── F2-4: Daily Briefing ──────────────────────────────────

/** Perfil del profesional autenticado (GET /api/professional/me).
 *  El campo `id` es ProfessionalProfile.id — distinto del ClientProfile.id
 *  que devuelve LoginResponseDTO.profileId. Usar este ID para ratings y
 *  cualquier endpoint que espere professionalId. (R-MOBILE-M2)
 */
export interface ProfessionalProfileDTO {
  id: number;
  fullName?: string | null;
  phone?: string | null;
  bio?: string | null;
  avatarUrl?: string | null;
  defaultSlotMinutes?: number | null;
  timezone?: string | null;
  minHoursBeforeChangeOrCancel?: number | null;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface BriefingAppointmentDTO {
  appointmentId: number;
  date: string;       // 'yyyy-MM-dd'
  startTime: string;  // 'HH:mm:ss'
  endTime: string;    // 'HH:mm:ss'
  status: string;
  clientId: number;
  clientName: string;
  clientPhone?: string | null;
  clientEmail?: string | null;
  serviceId: number;
  serviceName: string;
  roomName?: string | null;
  branchName?: string | null;
  visitCount: number;
  daysSinceLastVisit?: number | null;
  lastNote?: string | null;
  lastNoteId?: number | null;
}

export interface TodayBriefingDTO {
  date: string;       // 'yyyy-MM-dd'
  totalAppointments: number;
  completedCount: number;
  nextAppointment?: BriefingAppointmentDTO | null;
  upcomingAppointments: BriefingAppointmentDTO[];
  completedAppointments: BriefingAppointmentDTO[];
}

export interface BriefingPreferencesDTO {
  dailyBriefingEmailEnabled: boolean;
}

// ── Consumer D — Mock types (real DTOs pending Backend Batch 2) ───────────
// These shapes are designed to match D_IMPLEMENTATION_PLAN_2026-04-19 section B.2
// and consumer REST endpoints C.1-C.7. Replace with real backend DTOs once
// Worker-D and Worker-E complete (Batch 2 ~24-26 April).

/** Account status for consumer onboarding (AccountStatus enum from D plan) */
export type ConsumerAccountStatus = 'GHOST' | 'PENDING_CLAIM' | 'ACTIVE';

/** Request to register a new consumer via phone OTP flow */
export interface ConsumerRegisterRequest {
  /** E.164 format — primary key for WA identification */
  phone: string;
  fullName: string;
  /** Optional: email for cross-device access */
  email?: string;
}

/** Request to verify OTP code sent to phone */
export interface ConsumerOtpVerifyRequest {
  phone: string;
  code: string;
}

/** Consumer auth response after OTP verification */
export interface ConsumerAuthResponse {
  token: string;
  refreshToken: string;
  userId: number;
  phone: string;
  fullName: string;
  email?: string;
  accountStatus: ConsumerAccountStatus;
}

/** Request to resend OTP to phone */
export interface ConsumerResendOtpRequest {
  phone: string;
}

/** PermissionProfile embedded in CompanyConsumerLink (D plan section B.2) */
export interface PermissionProfileDTO {
  allowDirectBooking: boolean;
  allowAIPropose: boolean;
  allowCancel: boolean;
  allowReschedule: boolean;
  allowShareHistory: boolean;
  allowReminderSend: boolean;
  allowPaymentCollection: boolean;
}

/** A linked business (CompanyConsumerLink) as seen by the consumer (endpoint C.1) */
export interface CompanyConsumerLinkDTO {
  id: number;
  companyId: number;
  companyName: string;
  companyUsername?: string;
  companyLogoUrl?: string;
  companyCategory?: string;
  permissions: PermissionProfileDTO;
  isBlocked: boolean;
  firstContactAt?: string;
  lastVisitAt?: string;
  visitCount: number;
  /** Consent version — null means no active consent */
  activeConsentVersion?: string | null;
  lastConsentGrantedAt?: string | null;
  createdAt: string;
}

/** Request to update permissions for a linked business (endpoint C.3) */
export interface UpdatePermissionsRequest {
  allowDirectBooking?: boolean;
  allowAIPropose?: boolean;
  allowCancel?: boolean;
  allowReschedule?: boolean;
  allowShareHistory?: boolean;
  allowReminderSend?: boolean;
  allowPaymentCollection?: boolean;
}

/** Request to revoke access for a linked business (endpoint C.5) */
export interface RevokeConsentRequest {
  reason?: string;
}

/** Public business info resolved by @username (endpoint /api/public/businesses/@{username}) */
export interface BusinessByUsernameDTO {
  companyId: number;
  username: string;
  name: string;
  logoUrl?: string;
  category?: string;
  description?: string;
  /** Default permission profile offered to new consumers */
  defaultPermissions?: Partial<PermissionProfileDTO>;
}

// ==================== OWNER BILLING (Q-D5-7=C read-only V1.0) ====================
// These types mirror backend BillingStatusResponseDTO + enums.
// Mobile-side usage: read-only display only. No mutations from mobile V1.0.
// CEO decision 2026-04-28: mobile billing = option C = minimal plan name + redirect text.

/**
 * Subscription plan tiers. Must stay in sync with backend SubscriptionPlan enum.
 * Display names in Spanish for the mobile read-only screen.
 */
export type SubscriptionPlan = 'ESENCIAL' | 'ASISTENTE' | 'SECRETARIA' | 'OFICINA';

/**
 * Subscription lifecycle states. Must stay in sync with backend SubscriptionStatus enum.
 * PENDING_PAYMENT: transitional state while MP preapproval is in-flight (B04).
 */
export type SubscriptionStatus =
  | 'TRIAL'
  | 'ACTIVE'
  | 'PAST_DUE'
  | 'SUSPENDED'
  | 'CANCELLED'
  | 'PENDING_PAYMENT';

/**
 * Response from GET /api/owner/billing/status.
 * Backend: BillingStatusResponseDTO (OwnerBillingController).
 * Auth: OWNER role required. Professional-only users will get 403.
 */
export interface BillingStatusResponse {
  plan: SubscriptionPlan;
  status: SubscriptionStatus;
  /** ISO-8601 datetime when trial ends. Null for non-trial companies. */
  trialEndsAt?: string | null;
  /** Days remaining in trial. Null when status != TRIAL. 0 when trial is expired but scheduler hasn't run yet. */
  daysRemainingInTrial?: number | null;
  /** When the owner completed onboarding wizard and billing started. */
  subscriptionStartedAt?: string | null;
  /** Card brand for display ("visa", "master", "amex"). Null if no card on file. */
  paymentMethodBrand?: string | null;
  /** Last four digits of the saved card. Null if no card on file. */
  paymentMethodLastFour?: string | null;
}
