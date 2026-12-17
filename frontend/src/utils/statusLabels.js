/**
 * Centralized Spanish labels for all status codes used across VINDA.
 * Use getAppointmentStatusLabel(status) instead of rendering raw status strings.
 */

// Appointment / slot statuses
export const APPOINTMENT_STATUS_LABELS = {
  AVAILABLE: 'Disponible',
  PENDING: 'Pendiente',
  PENDING_APPROVAL: 'Pendiente de aprobación',
  PENDING_PROFESSIONAL_APPROVAL: 'Pendiente del profesional',
  EMERGENCY_PENDING: 'Emergencia pendiente',
  CONFIRMED: 'Confirmado',
  COMPLETED: 'Completado',
  CANCELLED: 'Cancelado',
  NO_SHOW: 'No se presentó',
  BLOCKED: 'Bloqueado',
};

// Coordination session statuses
export const COORDINATION_STATUS_LABELS = {
  OPEN: 'Abierta',
  RESOLVED: 'Resuelta',
  CANCELLED: 'Cancelada',
  EXPIRED: 'Expirada',
};

// Coordination participant statuses
export const COORDINATION_PARTICIPANT_STATUS_LABELS = {
  INVITED: 'Invitado',
  JOINED: 'Participando',
  DECLINED: 'Rechazó',
};

// Membership / plan statuses
export const MEMBERSHIP_STATUS_LABELS = {
  ACTIVE: 'Activa',
  INACTIVE: 'Inactiva',
  EXPIRED: 'Vencida',
  CANCELLED: 'Cancelada',
  PENDING_PAYMENT: 'Pendiente de pago',
};

/**
 * Get the Spanish label for an appointment status.
 * Falls back to the raw value if not found.
 * @param {string} status
 * @returns {string}
 */
export const getAppointmentStatusLabel = (status) =>
  APPOINTMENT_STATUS_LABELS[status] ?? status ?? '—';

/**
 * Get the Spanish label for a coordination session status.
 * @param {string} status
 * @returns {string}
 */
export const getCoordinationStatusLabel = (status) =>
  COORDINATION_STATUS_LABELS[status] ?? status ?? '—';

/**
 * Get the Spanish label for a coordination participant status.
 * @param {string} status
 * @returns {string}
 */
export const getParticipantStatusLabel = (status) =>
  COORDINATION_PARTICIPANT_STATUS_LABELS[status] ?? status ?? '—';

/**
 * Get the Spanish label for a membership status.
 * @param {string} status
 * @returns {string}
 */
export const getMembershipStatusLabel = (status) =>
  MEMBERSHIP_STATUS_LABELS[status] ?? status ?? '—';
