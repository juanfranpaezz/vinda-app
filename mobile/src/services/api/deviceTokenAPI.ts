import { httpClient } from './httpClient';
import type { DeviceTokenRequestDTO } from '../../types/api';

/**
 * API para registrar y eliminar Expo Push Tokens.
 *
 * Flujo de uso:
 * 1. Al iniciar sesión exitosa: llamar registerToken() con el token de Expo
 * 2. Al hacer logout: llamar unregisterToken() para dejar de recibir pushes en este dispositivo
 *
 * El backend maneja deduplicación (si el token ya existe para el usuario, no hace nada).
 */
export const deviceTokenAPI = {
  /**
   * Registra un Expo Push Token para el usuario autenticado.
   * Idempotente — si el token ya existe, el backend lo ignora.
   */
  registerToken(data: DeviceTokenRequestDTO): Promise<void> {
    return httpClient.post('/api/device-tokens', data).then(() => undefined);
  },

  /**
   * Elimina un Expo Push Token del usuario autenticado.
   * Llamar en logout para dejar de recibir notificaciones en este dispositivo.
   */
  unregisterToken(data: DeviceTokenRequestDTO): Promise<void> {
    return httpClient.delete('/api/device-tokens', { data }).then(() => undefined);
  },

  /**
   * Confirma asistencia a un turno desde la push notification.
   * Llamar cuando el usuario toca "Confirmar asistencia" en la notificación.
   */
  confirmAttendance(appointmentId: number): Promise<void> {
    return httpClient
      .patch(`/api/client/appointments/${appointmentId}/confirm-attendance`)
      .then(() => undefined);
  },
};
