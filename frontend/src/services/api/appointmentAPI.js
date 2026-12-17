import { api, httpClient } from '../httpClient';

/**
 * Obtiene los appointments de un profesional con filtros opcionales.
 *
 * @param {Object} params - Parámetros de filtro
 * @param {string} params.startDate - Fecha de inicio (YYYY-MM-DD)
 * @param {string} params.endDate - Fecha de fin (YYYY-MM-DD)
 * @param {string} params.status - Estado opcional (AVAILABLE, CONFIRMED, etc.)
 * @param {number} params.companyId - ID de empresa para filtrar (multi-tenant)
 * @param {number} params.page - Número de página (default: 0)
 * @param {number} params.size - Tamaño de página (default: 20)
 * @returns {Promise} Response con {content, page, totalElements, totalPages, ...}
 */
export const getProfessionalAppointments = (params = {}) => {
  const { startDate, endDate, status, companyId, page, size } = params;
  return api.get('/professional/appointments', {
    params: {
      ...(startDate    && { startDate }),
      ...(endDate      && { endDate }),
      ...(status       && { status }),
      ...(companyId    && { companyId }),
      ...(page !== undefined && { page }),
      ...(size !== undefined && { size }),
    },
  });
};

/**
 * Obtiene appointments de un profesional específico en una empresa (Owner/Supervisor).
 *
 * @param {number} companyId - ID de la empresa
 * @param {number} professionalId - ID del profesional
 * @param {Object} params - Parámetros de filtro
 * @returns {Promise}
 */
export const getOwnerProfessionalAppointments = (companyId, professionalId, params = {}) => {
  const { startDate, endDate, status, page, size } = params;
  return api.get(
    `/owner/companies/${companyId}/professionals/${professionalId}/appointments`,
    {
      params: {
        ...(startDate    && { startDate }),
        ...(endDate      && { endDate }),
        ...(status       && { status }),
        ...(page !== undefined && { page }),
        ...(size !== undefined && { size }),
      },
    }
  );
};

/**
 * Cancela un appointment.
 *
 * @param {number} appointmentId - ID del appointment
 * @param {string} reason - Razón de cancelación
 * @returns {Promise} Appointment actualizado
 */
export const cancelAppointment = (appointmentId, reason) =>
  api.patch(`/professional/appointments/${appointmentId}/cancel`, { reason });

/**
 * Confirma un appointment.
 *
 * @param {number} appointmentId - ID del appointment
 * @returns {Promise} Appointment actualizado
 */
export const confirmAppointment = (appointmentId) =>
  api.patch(`/professional/appointments/${appointmentId}/confirm`, {});

/**
 * Reserva un appointment AVAILABLE (turno disponible).
 * El cliente se une a un turno ya generado.
 *
 * @param {number} appointmentId - ID del appointment a reservar
 * @returns {Promise} Appointment actualizado con el cliente agregado
 */
export const bookAppointment = (appointmentId) =>
  api.post(`/client/appointments/${appointmentId}/book`, {});

/**
 * Marca un turno como NO_SHOW (profesional).
 */
export const markNoShowProfessional = (appointmentId, { justified = false, note = null } = {}) =>
  api.patch(`/professional/appointments/${appointmentId}/no-show`, { justified, note });

/**
 * Marca un turno como asistido/COMPLETED (profesional).
 */
export const markAttendedProfessional = (appointmentId) =>
  api.patch(`/professional/appointments/${appointmentId}/mark-attended`);

/**
 * Marca un turno como NO_SHOW (owner).
 */
export const markNoShowOwner = (appointmentId, { justified = false, note = null } = {}) =>
  api.patch(`/owner/appointments/${appointmentId}/no-show`, { justified, note });

/**
 * Marca un turno como asistido/COMPLETED (owner).
 */
export const markAttendedOwner = (appointmentId) =>
  api.patch(`/owner/appointments/${appointmentId}/mark-attended`);

/**
 * Registra o actualiza el pago manual del turno (owner). PAGO-01.
 * @param {number} appointmentId
 * @param {{ paid: boolean, paymentMethod?: string, amount?: number }} body - paymentMethod: CASH|CARD|TRANSFER|MERCADO_PAGO|OTHER (requerido si paid=true)
 */
export const markPaymentOwner = (appointmentId, body) =>
  api.patch(`/owner/appointments/${appointmentId}/payment`, body);

/**
 * Registra o actualiza el pago manual del turno (profesional). PAGO-01.
 */
export const markPaymentProfessional = (appointmentId, body) =>
  api.patch(`/professional/appointments/${appointmentId}/payment`, body);

/**
 * Descarga .ics del turno (cliente participante). Usa axios + blob + refresh JWT vía httpClient.
 */
/**
 * Reserva un turno AVAILABLE buscando por criterios (fecha, hora, servicio, sucursal).
 * Alias del flujo de reserva pública — equivalente a ClientAPI.bookAppointmentBySlot.
 */
export const bookBySlot = (data) =>
  api.post('/client/appointments/book-by-slot', data);

/**
 * Preview de fechas para una serie recurrente (V1.0 — GAP #9).
 * Devuelve N OccurrencePreview con available=true/false + razón si no.
 * Llamar ANTES de bookRecurring para mostrar al cliente las fechas calculadas.
 *
 * DEAD CODE NOTICE 2026-05-29: el UI cliente que llamaba esta función (RecurringBookingPanel)
 * fue eliminado por directiva CEO (recurring no es V1.0 Laura). Endpoint backend y este wrapper
 * quedan disponibles para V1.1. Cancel sigue activo (clientes con series creadas antes del fix
 * pueden cancelarlas desde "Mis turnos" — flujo legacy, NO se removió).
 */
export const previewRecurringBooking = (data) =>
  api.post('/client/appointments/recurring/preview', data);

/**
 * Crea la serie completa de turnos recurrentes. Si UN slot falla, rollback total
 * (el backend lanza 400/500 con mensaje en castellano apto para mostrar al cliente).
 */
export const bookRecurringSeries = (data) =>
  api.post('/client/appointments/book-recurring', data);

// DEAD CODE REMOVED 2026-05-29 (CEO directive Q3): cancelRecurringSeries wrapper eliminado.
// Razón: DB recién dropeada → no hay series legacy → ningún cliente puede tener una serie creada
// que cancelar. El UI cliente que llamaba esta función ya fue removido junto con bookRecurringSeries.
// Backend endpoint DELETE /client/appointments/recurring/{seriesId} queda VIVO (backlog V1.1)
// por directiva CEO; cuando recurring se reactive, agregar el wrapper de nuevo acá.

/**
 * Reserva un turno existente por ID (cliente).
 */
export const bookById = (appointmentId) =>
  api.post(`/client/appointments/${appointmentId}/book`, {});

/**
 * Obtiene un appointment del cliente por ID.
 */
export const getAppointmentById = (appointmentId) =>
  api.get(`/client/appointments/${appointmentId}`);

/**
 * Alias de getAppointmentById para compatibilidad.
 */
export const getAppointment = (appointmentId) =>
  api.get(`/client/appointments/${appointmentId}`);

/**
 * Cancela un appointment (cliente).
 */
export const cancelClientAppointment = (appointmentId, cancellationReason) =>
  api.patch(`/client/appointments/${appointmentId}/cancel`,
    cancellationReason ? { cancellationReason } : {});

/**
 * Reprograma un appointment (cliente).
 */
export const rescheduleClientAppointment = (appointmentId, data) =>
  api.patch(`/client/appointments/${appointmentId}/reschedule`, data);

export const downloadClientAppointmentIcal = async (appointmentId) => {
  try {
    const response = await httpClient.get(`/client/appointments/${appointmentId}/ical`, {
      responseType: 'blob',
    });
    const blob = response.data;
    const ct = response.headers['content-type'] || '';
    if (ct.includes('application/json') || (blob.type && blob.type.includes('application/json'))) {
      const text = await blob.text();
      const j = JSON.parse(text);
      throw new Error(j.message || j.error || 'No se pudo generar el calendario');
    }
    const url = URL.createObjectURL(blob);
    try {
      const a = document.createElement('a');
      a.href = url;
      a.download = `vinda-turno-${appointmentId}.ics`;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
    } finally {
      URL.revokeObjectURL(url);
    }
  } catch (e) {
    const data = e.response?.data;
    if (data instanceof Blob) {
      const text = await data.text();
      try {
        const j = JSON.parse(text);
        throw new Error(j.message || j.error || e.message || 'Error al descargar');
      } catch (parseErr) {
        if (parseErr instanceof SyntaxError) {
          throw new Error(e.message || 'Error al descargar');
        }
        throw parseErr;
      }
    }
    throw e;
  }
};

/**
 * Compatibility object for files that import appointmentAPI as a namespace.
 * Mirrors the shape of the legacy utils/api.js appointmentAPI object.
 */
export const appointmentAPI = {
  bookBySlot,
  previewRecurringBooking,
  bookRecurringSeries,
  // cancelRecurringSeries removido 2026-05-29 — ver comentario arriba en el archivo.
  bookById,
  getById: getAppointmentById,
  getAppointment,
  cancel: cancelClientAppointment,
  reschedule: rescheduleClientAppointment,
  rescheduleAppointment: rescheduleClientAppointment,
  getProfessionalAppointments,
  getOwnerProfessionalAppointments,
  cancelAppointment,
  confirmAppointment,
  bookAppointment,
  markNoShowProfessional,
  markAttendedProfessional,
  markNoShowOwner,
  markAttendedOwner,
  markPaymentOwner,
  markPaymentProfessional,
  downloadClientAppointmentIcal,
};
