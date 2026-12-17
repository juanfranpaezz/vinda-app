// API pública de disponibilidad — no requiere autenticación para consultar
import { api } from '../httpClient';

export const publicAvailabilityAPI = {
  /**
   * Obtiene tarjetas iniciales (empresas, profesionales, sucursales) para "Nuevo Turno".
   * No requiere autenticación.
   *
   * @param {number} [limit=20] - Cantidad de tarjetas a obtener (máx 50)
   * @returns {Promise<Array>} Array de SearchResultCardDTO
   */
  getInitialSearchCards: (limit = 20) =>
    api.get(`/professionals/search/initial-cards?limit=${limit}`),

  /**
   * Obtiene slots disponibles de un profesional.
   * Endpoint público, no requiere autenticación para consultar.
   *
   * @param {number} professionalId - ID del profesional
   * @param {string} startDate - Fecha inicio (YYYY-MM-DD)
   * @param {string} endDate - Fecha fin (YYYY-MM-DD)
   * @param {number} [branchId] - (Opcional) Filtrar por sucursal
   * @returns {Promise<Array>} Array de AvailabilitySlotDTO
   */
  getProfessionalAvailability: (professionalId, startDate, endDate, branchId = null) => {
    const params = new URLSearchParams({ startDate, endDate });
    if (branchId) params.append('branchId', branchId);
    return api.get(`/professionals/${professionalId}/appointments/available?${params.toString()}`);
  },

  /**
   * Reserva un slot disponible.
   * Requiere autenticación.
   *
   * @param {Object} bookingData - Datos de la reserva
   * @param {number} bookingData.appointmentId - ID del appointment a reservar
   * @param {string} [bookingData.notes] - Notas opcionales
   * @returns {Promise<Object>} AppointmentResponseDTO
   */
  bookSlot: (bookingData) => api.post('/professionals/appointments/book', bookingData),
};
