// API para operaciones del owner de empresa
import { api } from '../httpClient';

export const ownerAPI = {
  // ==================== COMPANY ====================

  registerCompany: (data) =>
    api.post('/owner/company', data),

  getCompany: () =>
    api.get('/owner/company'),

  updateCompany: (data) =>
    api.put('/owner/company', data),

  // ==================== BRANCHES ====================

  getBranches: () =>
    api.get('/owner/branches'),

  createBranch: (data) =>
    api.post('/owner/branches', data),

  updateBranch: (branchId, data) =>
    api.put(`/owner/branches/${branchId}`, data),

  deleteBranch: (branchId) =>
    api.delete(`/owner/branches/${branchId}`),

  // ==================== ROOMS ====================

  getRooms: (branchId) =>
    api.get(`/owner/branches/${branchId}/rooms`),

  createRoom: (branchId, data) =>
    api.post(`/owner/branches/${branchId}/rooms`, data),

  updateRoom: (branchId, roomId, data) =>
    api.put(`/owner/branches/${branchId}/rooms/${roomId}`, data),

  deleteRoom: (branchId, roomId) =>
    api.delete(`/owner/branches/${branchId}/rooms/${roomId}`),

  // ==================== ROOM APPOINTMENTS ====================

  /**
   * Genera appointments masivamente desde un patrón.
   */
  generateRoomAppointments: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/appointments/generate`, data),

  /**
   * Crea un appointment único (fecha + hora específica).
   */
  createSingleRoomAppointment: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/appointments/single`, data),

  /**
   * Preview de generación de appointments.
   */
  previewRoomAppointments: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/appointments/preview`, data),

  /**
   * Elimina appointments por lote (batchId).
   */
  deleteRoomAppointmentsBatch: (roomId, batchId) =>
    api.delete(`/owner/rooms/${roomId}/appointments/batch/${batchId}`),

  /**
   * Eliminación masiva de horarios.
   */
  bulkDeleteRoomSchedule: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/schedule/bulk-delete`, data),

  /**
   * Preview de eliminación masiva de horarios.
   */
  previewBulkDeleteRoomSchedule: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/schedule/bulk-delete/preview`, data),

  /**
   * Preview de edición masiva de appointments.
   */
  previewBulkEditRoomSchedule: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/appointments/bulk-edit/preview`, data),

  /**
   * Aplica edición masiva de appointments.
   */
  bulkEditRoomSchedule: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/appointments/bulk-edit`, data),

  /**
   * Obtiene appointments (turnos) de una sala en un rango de fechas.
   */
  getRoomAppointments: (roomId, startDate, endDate) =>
    api.get(`/owner/rooms/${roomId}/appointments`, { params: { startDate, endDate } }),

  /**
   * Obtiene el detalle completo de un appointment por ID (unificado multi-rol).
   */
  getAppointmentById: (appointmentId) =>
    api.get(`/appointments/${appointmentId}`),

  /**
   * Obtiene profesionales asignados a una sala.
   */
  getRoomAssignedProfessionals: (roomId) =>
    api.get(`/owner/rooms/${roomId}/assigned-professionals`),

  // ==================== BATCHES ====================

  getBatches: (roomId) =>
    api.get(`/owner/rooms/${roomId}/batches`),

  getBatchInfo: (roomId, batchId) =>
    api.get(`/owner/rooms/${roomId}/batches/${batchId}`),

  previewBatchEdit: (roomId, batchId, data) =>
    api.post(`/owner/rooms/${roomId}/batches/${batchId}/edit/preview`, data),

  editBatch: (roomId, batchId, data) =>
    api.put(`/owner/rooms/${roomId}/batches/${batchId}`, data),

  // ==================== ROOM SCHEDULES ====================

  getRoomSchedules: (roomId) =>
    api.get(`/owner/rooms/${roomId}/schedules`),

  createRoomSchedule: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/schedules`, data),

  updateRoomSchedule: (roomId, scheduleId, data) =>
    api.put(`/owner/rooms/${roomId}/schedules/${scheduleId}`, data),

  deleteRoomSchedule: (roomId, scheduleId) =>
    api.delete(`/owner/rooms/${roomId}/schedules/${scheduleId}`),

  // ==================== ROOM ASSIGNMENTS ====================

  createRoomAssignment: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/assignments`, data),

  getRoomAssignments: (roomId) =>
    api.get(`/owner/rooms/${roomId}/assignments`),

  deleteRoomAssignment: (assignmentId) =>
    api.delete(`/owner/room-assignments/${assignmentId}`),

  getProfessionalRoomAssignments: (roomId) =>
    api.get(`/owner/rooms/${roomId}/assignments`),

  assignProfessionalToRoom: (roomId, data) =>
    api.post(`/owner/rooms/${roomId}/assignments`, data),

  removeProfessionalFromRoom: (roomId, assignmentId) =>
    api.delete(`/owner/rooms/${roomId}/assignments/${assignmentId}`),

  // ==================== CHANGE REQUESTS ====================

  getChangeRequests: (companyId, status = 'PENDING') =>
    api.get('/owner/change-requests', { params: { companyId, status } }),

  approveChangeRequest: (requestId, data) =>
    api.post(`/owner/change-requests/${requestId}/approve`, data),

  rejectChangeRequest: (requestId, data) =>
    api.post(`/owner/change-requests/${requestId}/reject`, data),

  // ==================== PROFESSIONALS ====================

  getProfessionals: (companyId) =>
    api.get('/owner/professionals', { params: companyId ? { companyId } : undefined }),

  inviteProfessional: (data) =>
    api.post('/owner/professionals/invite', data),

  removeProfessional: (professionalId) =>
    api.delete(`/owner/professionals/${professionalId}`),

  updateProfessionalAssignment: (professionalId, data) =>
    api.patch(`/owner/professionals/${professionalId}`, data),

  // ==================== PROFESSIONAL SERVICES ====================

  getProfessionalServices: (professionalId) =>
    api.get(`/owner/professionals/${professionalId}/services`),

  assignServiceToProfessional: (professionalId, serviceId) =>
    api.post(`/owner/professionals/${professionalId}/services`, { serviceId }),

  removeServiceFromProfessional: (professionalId, serviceId) =>
    api.delete(`/owner/professionals/${professionalId}/services/${serviceId}`),

  previewServiceRemoval: (professionalId, serviceId) =>
    api.get(`/owner/professionals/${professionalId}/services/${serviceId}/removal-preview`),

  // ==================== CLIENTS ====================

  getClients: () =>
    api.get('/owner/clients'),

  // ==================== ABSENCES ====================

  listAbsences: () =>
    api.get('/owner/absences'),

  listPendingAbsences: () =>
    api.get('/owner/absences/pending'),

  getAbsence: (id) =>
    api.get(`/owner/absences/${id}`),

  registerAbsence: (data) =>
    api.post('/owner/absences', data),

  approveAbsence: (id) =>
    api.patch(`/owner/absences/${id}/approve`),

  rejectAbsence: (id, data = {}) =>
    api.patch(`/owner/absences/${id}/reject`, data),

  cancelAbsence: (id) =>
    api.patch(`/owner/absences/${id}/cancel`),

  getAbsenceImpactPreview: (id) =>
    api.get(`/owner/absences/${id}/impact-preview`),

  // ==================== CHAT CONFIG ====================

  getChatConfig: () =>
    api.get('/owner/chat-config'),

  updateChatConfig: (data) =>
    api.put('/owner/chat-config', data),

  // ==================== DAY AGENDA ====================

  /**
   * Agenda del día: todos los turnos de la empresa agrupados por profesional.
   */
  getDayAgenda: (companyId, date) =>
    api.get(`/owner/companies/${companyId}/agenda`, { params: { date } }),

  // ==================== ATTENDANCE / APPOINTMENTS ====================

  markAttended: (appointmentId) =>
    api.patch(`/owner/appointments/${appointmentId}/mark-attended`),

  markNoShow: (appointmentId, justified = false, note = null) =>
    api.patch(`/owner/appointments/${appointmentId}/no-show`, { justified, note }),

  markAsPaid: (appointmentId, paymentMethod = 'CASH', amount = null, paid = true) =>
    api.patch(`/owner/appointments/${appointmentId}/payment`, { paid, paymentMethod, amount }),

  // ==================== MANUAL CONFIRMATION FLOW (EJE 16 — V1.0 Laura — 2026-05-22) ====================
  //
  // Endpoints para el panel del coordinator (Andy SUPERVISOR / owner) cuando la empresa
  // tiene manualConfirmationRequired=true. Backend endpoints viven en
  // OwnerAppointmentController.java líneas 208-238.

  /**
   * Lista los turnos PENDING manuales de la empresa (que requieren confirmación manual).
   * Accesible por OWNER y SUPERVISOR (coordinator) — el backend valida con validateOwnerAccess.
   * Cada AppointmentResponseDTO incluye prefilledWhatsAppUrl listo para usar en el botón WA.
   *
   * @returns {Promise<Array<AppointmentResponseDTO>>} lista de pendientes manuales
   */
  getManualPendingAppointments: () =>
    api.get('/owner/appointments/pending-manual'),

  /**
   * Confirma manualmente un turno PENDING (Flujo Laura): PENDING → CONFIRMED.
   * Llamado por el coordinator después del contacto WhatsApp con el cliente.
   *
   * @param {number} appointmentId
   * @returns {Promise<AppointmentResponseDTO>}
   */
  confirmManualAppointment: (appointmentId) =>
    api.post(`/owner/appointments/${appointmentId}/confirm-manual`),

  /**
   * FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): undo del confirm-manual dentro de ventana corta (5min).
   * Revierte CONFIRMED → PENDING+manualPendingConfirm=true. Si pasó la ventana, backend devuelve
   * 422 con mensaje "Ya pasó el tiempo para deshacer (límite 5min)".
   *
   * NO notifica al cliente del undo (V1.0): Andy debe avisar manualmente si ya recibió el email.
   *
   * @param {number} appointmentId
   * @returns {Promise<AppointmentResponseDTO>}
   */
  unconfirmManualAppointment: (appointmentId) =>
    api.post(`/owner/appointments/${appointmentId}/unconfirm-manual`),

  /**
   * Cancela un turno PENDING (cualquier tipo) — reusa endpoint existente PATCH /cancel.
   * Por qué reusar: el endpoint legacy ya soporta cancelación owner-side con reason; agregar
   * un /manual-cancel separado sería duplicación sin ganancia. El flujo manual mismo libera
   * el slot porque cancelAppointment ya lo hace para todos los status.
   *
   * @param {number} appointmentId
   * @param {string} reason - razón visible al cliente (default: "Turno cancelado por el dueño")
   * @returns {Promise<AppointmentResponseDTO>}
   */
  cancelManualAppointment: (appointmentId, reason) =>
    api.patch(`/owner/appointments/${appointmentId}/cancel`, { reason }),

  /**
   * Registra el pago manual (seña o saldo) de un turno.
   *
   * @param {number} appointmentId
   * @param {Object} body - { paid: true, paymentType: 'DEPOSIT'|'REMAINING', paymentMethod, amount }
   *                       paymentType null = comportamiento legacy PAGO-01 (un solo pago total).
   *                       paymentType DEPOSIT|REMAINING = persiste en manualPaymentMethodDeposit/Remaining + manualDepositAmount/RemainingAmount + manualDepositPaidAt/RemainingPaidAt.
   * @returns {Promise<AppointmentResponseDTO>}
   */
  markManualPayment: (appointmentId, body) =>
    api.patch(`/owner/appointments/${appointmentId}/payment`, body),
};
