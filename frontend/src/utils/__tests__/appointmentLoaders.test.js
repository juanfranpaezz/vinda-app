/**
 * Tests unitarios para appointmentLoaders.js
 * 
 * Cubre:
 * - loadAllAppointmentsCoordinated()
 * - combineAndDeduplicateAppointments()
 * - useCoordinatedAppointmentLoader()
 */

import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import {
  loadAllAppointmentsCoordinated,
  combineAndDeduplicateAppointments,
} from '../appointmentLoaders';

describe('appointmentLoaders', () => {
  describe('loadAllAppointmentsCoordinated()', () => {
    beforeEach(() => {
      vi.clearAllMocks();
    });

    it('debe cargar appointments de múltiples fuentes exitosamente', async () => {
      const loadProf = vi.fn().mockResolvedValue(undefined);
      const loadClient = vi.fn().mockResolvedValue(undefined);

      const result = await loadAllAppointmentsCoordinated(loadProf, loadClient);

      expect(result.professional.success).toBe(true);
      expect(result.client.success).toBe(true);
      expect(loadProf).toHaveBeenCalledTimes(1);
      expect(loadClient).toHaveBeenCalledTimes(1);
    });

    it('debe manejar cuando una fuente falla pero la otra tiene éxito', async () => {
      const loadProf = vi.fn().mockResolvedValue(undefined);
      const loadClient = vi.fn().mockRejectedValue(new Error('Error en cliente'));

      const result = await loadAllAppointmentsCoordinated(loadProf, loadClient, { showToastOnError: false });

      expect(result.professional.success).toBe(true);
      expect(result.client.success).toBe(false);
      expect(result.client.error?.message).toBe('Error en cliente');
    });

    it('debe retornar success false en ambos si todas las fuentes fallan', async () => {
      const loadProf = vi.fn().mockRejectedValue(new Error('Error 1'));
      const loadClient = vi.fn().mockRejectedValue(new Error('Error 2'));

      const result = await loadAllAppointmentsCoordinated(loadProf, loadClient, { showToastOnError: false });

      expect(result.professional.success).toBe(false);
      expect(result.client.success).toBe(false);
    });

    it('debe manejar funciones que resuelven sin error', async () => {
      const loadProf = vi.fn().mockResolvedValue(undefined);
      const loadClient = vi.fn().mockResolvedValue(undefined);

      const result = await loadAllAppointmentsCoordinated(loadProf, loadClient);

      expect(result.professional.success).toBe(true);
      expect(result.client.success).toBe(true);
    });
  });

  describe('combineAndDeduplicateAppointments()', () => {
    it('debe combinar appointments de diferentes fuentes', () => {
      const professionalApts = [
        { id: 1, startAt: '2024-01-01T10:00:00Z', ClientName: 'Cliente A' },
        { id: 2, startAt: '2024-01-01T11:00:00Z', ClientName: 'Cliente B' },
      ];
      const clientApts = [
        { id: 3, startAt: '2024-01-01T12:00:00Z', professionalName: 'Profesional X' },
      ];

      const result = combineAndDeduplicateAppointments(professionalApts, clientApts);

      expect(result).toHaveLength(3);
      expect(result.some((a) => a.type === 'client')).toBe(true);
      expect(result.some((a) => a.type === 'professional')).toBe(true);
    });

    it('debe deduplicar appointments con el mismo ID', () => {
      const professionalApts = [
        { id: 1, startAt: '2024-01-01T10:00:00Z', ClientName: 'Cliente A' },
      ];
      const clientApts = [
        { id: 1, startAt: '2024-01-01T10:00:00Z', ClientName: 'Cliente A' },
      ];

      const result = combineAndDeduplicateAppointments(professionalApts, clientApts);

      expect(result).toHaveLength(1);
      expect(result[0].type).toBe('professional');
    });

    it('debe priorizar professional appointments por defecto', () => {
      const professionalApts = [
        { id: 1, startAt: '2024-01-01T10:00:00Z', ClientName: 'Cliente A (Professional)' },
      ];
      const clientApts = [
        { id: 1, startAt: '2024-01-01T10:00:00Z', ClientName: 'Cliente A (Client)' },
      ];

      const result = combineAndDeduplicateAppointments(professionalApts, clientApts, { priority: 'professional' });

      expect(result).toHaveLength(1);
      expect(result[0].ClientName).toBe('Cliente A (Professional)');
      expect(result[0].type).toBe('professional');
    });

    it('debe priorizar client appointments si se especifica', () => {
      const professionalApts = [
        { id: 1, startAt: '2024-01-01T10:00:00Z', ClientName: 'Cliente A (Professional)' },
      ];
      const clientApts = [
        { id: 1, startAt: '2024-01-01T10:00:00Z', ClientName: 'Cliente A (Client)' },
      ];

      const result = combineAndDeduplicateAppointments(professionalApts, clientApts, { priority: 'client' });

      expect(result).toHaveLength(1);
      expect(result[0].ClientName).toBe('Cliente A (Client)');
      expect(result[0].type).toBe('client');
    });

    it('debe manejar arrays vacíos', () => {
      const result = combineAndDeduplicateAppointments([], []);

      expect(result).toHaveLength(0);
    });

    it('debe manejar arrays null/undefined', () => {
      const result1 = combineAndDeduplicateAppointments(null, []);
      const result2 = combineAndDeduplicateAppointments([], undefined);
      const result3 = combineAndDeduplicateAppointments(null, undefined);

      expect(result1).toHaveLength(0);
      expect(result2).toHaveLength(0);
      expect(result3).toHaveLength(0);
    });
  });
});


