// Importar función request directamente
// NEW-03 W-B10b: privacy-mode crash protection
import { safeGetItem } from './safeLocalStorage';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api';

const request = async (endpoint, options = {}) => {
  const url = `${API_BASE_URL}${endpoint}`;
  const config = {
    headers: {
      'Content-Type': 'application/json',
      ...options.headers,
    },
    ...options,
  };

  const token = safeGetItem('vinda_token');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }

  const response = await fetch(url, config);
  
  if (!response.ok) {
    const errorData = await response.json().catch(() => ({ message: 'Request error' }));
    const error = new Error(errorData.error || errorData.message || `Error ${response.status}`);
    error.status = response.status;
    throw error;
  }

  if (response.status === 204) {
    return null;
  }

  return await response.json();
};

/**
 * API Client para gestión de horarios de profesionales (Owner).
 */

export const scheduleManagementAPI = {
  /**
   * Obtiene detalles completos de un profesional.
   */
  getProfessionalDetails: async (professionalId, companyId) => {
    return request(`/owner/professionals/${professionalId}/details?companyId=${companyId}`);
  },

  /**
   * Obtiene resumen de horarios (disponibles + reservados).
   */
  getScheduleOverview: async (professionalId, companyId, startDate, endDate) => {
    const params = new URLSearchParams({
      companyId,
      startDate: startDate.toISOString().split('T')[0],
      endDate: endDate.toISOString().split('T')[0]
    });
    return request(`/owner/professionals/${professionalId}/schedule-overview?${params.toString()}`);
  },

  /**
   * Actualiza horarios de un profesional.
   * Si tiene permisos → actualiza directo.
   * Si no → crea solicitud.
   */
  updateSchedule: async (professionalId, companyId, newSchedule) => {
    return request(`/owner/professionals/${professionalId}/schedule?companyId=${companyId}`, {
      method: 'PUT',
      body: JSON.stringify(newSchedule)
    });
  },

  /**
   * Verifica si puede gestionar horarios directamente.
   */
  canManageDirectly: async (professionalId, companyId) => {
    return request(`/owner/professionals/${professionalId}/can-manage-directly?companyId=${companyId}`);
  }
};

/**
 * API Client para solicitudes de cambio de horarios (Professional).
 */
export const scheduleRequestsAPI = {
  /**
   * Obtiene solicitudes pendientes del profesional.
   */
  getPendingRequests: async () => {
    return request('/professional/schedule-requests/pending');
  },

  /**
   * Obtiene detalles de una solicitud específica.
   */
  getRequestDetails: async (requestId) => {
    return request(`/professional/schedule-requests/${requestId}`);
  },

  /**
   * Aprueba una solicitud de cambio de horarios.
   */
  approveRequest: async (requestId, message = '') => {
    return request(`/professional/schedule-requests/${requestId}/approve`, {
      method: 'POST',
      body: JSON.stringify({ message })
    });
  },

  /**
   * Rechaza una solicitud de cambio de horarios.
   */
  rejectRequest: async (requestId, message = '') => {
    return request(`/professional/schedule-requests/${requestId}/reject`, {
      method: 'POST',
      body: JSON.stringify({ message })
    });
  }
};

