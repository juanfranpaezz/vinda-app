export interface User {
  userId: number;
  email: string;
  firstName?: string;
  lastName?: string;
  /** Derived from ClientProfile.fullName — present after profile fetch on login */
  fullName?: string;
  role: string;
  profileId: number;
}

export interface AuthState {
  user: User | null;
  token: string | null;
  refreshToken: string | null;
  isAuthenticated: boolean;
  loading: boolean;
  currentCompany: CurrentCompany | null;
  currentRole: 'CLIENT' | 'PROFESSIONAL' | null;
  isProfessional: boolean;
  isClient: boolean;
}

export interface CurrentCompany {
  companyId: number;
  companyName: string;
  role: string;
  branchId?: number;
  branchName?: string;
  /** §32 — profesional solo horarios en esta empresa */
  scheduleOnly?: boolean;
}

export type AppointmentStatus =
  | 'PENDING'
  | 'CONFIRMED'
  | 'CANCELLED'
  | 'COMPLETED'
  | 'NO_SHOW'
  | 'PENDING_APPROVAL';
