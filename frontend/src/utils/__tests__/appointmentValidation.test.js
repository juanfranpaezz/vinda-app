/**
 * Tests unitarios para appointmentValidation.js
 * 
 * Cubre:
 * - detectTimeOverlap()
 * - validateNoOverlap()
 * - validateWithinAvailableSlots()
 * - validateAppointment()
 * - Edge cases y casos límite
 */

import { describe, it, expect, beforeEach } from 'vitest';
import {
  detectTimeOverlap,
  validateNoOverlap,
  validateWithinAvailableSlots,
  validateAppointment,
} from '../appointmentValidation';
import { parseISO } from 'date-fns';

describe('appointmentValidation', () => {
  describe('detectTimeOverlap()', () => {
    it('debe detectar solapamiento cuando los rangos se superponen', () => {
      const start1 = new Date('2024-01-01T10:00:00Z');
      const end1 = new Date('2024-01-01T11:00:00Z');
      const start2 = new Date('2024-01-01T10:30:00Z');
      const end2 = new Date('2024-01-01T11:30:00Z');

      expect(detectTimeOverlap(start1, end1, start2, end2)).toBe(true);
    });

    it('debe detectar solapamiento cuando un rango contiene al otro', () => {
      const start1 = new Date('2024-01-01T10:00:00Z');
      const end1 = new Date('2024-01-01T12:00:00Z');
      const start2 = new Date('2024-01-01T10:30:00Z');
      const end2 = new Date('2024-01-01T11:30:00Z');

      expect(detectTimeOverlap(start1, end1, start2, end2)).toBe(true);
    });

    it('NO debe detectar solapamiento cuando los rangos son adyacentes', () => {
      const start1 = new Date('2024-01-01T10:00:00Z');
      const end1 = new Date('2024-01-01T11:00:00Z');
      const start2 = new Date('2024-01-01T11:00:00Z');
      const end2 = new Date('2024-01-01T12:00:00Z');

      expect(detectTimeOverlap(start1, end1, start2, end2)).toBe(false);
    });

    it('NO debe detectar solapamiento cuando los rangos no se tocan', () => {
      const start1 = new Date('2024-01-01T10:00:00Z');
      const end1 = new Date('2024-01-01T11:00:00Z');
      const start2 = new Date('2024-01-01T12:00:00Z');
      const end2 = new Date('2024-01-01T13:00:00Z');

      expect(detectTimeOverlap(start1, end1, start2, end2)).toBe(false);
    });

    it('debe retornar false si alguna fecha es inválida', () => {
      expect(detectTimeOverlap(null, new Date(), new Date(), new Date())).toBe(false);
      expect(detectTimeOverlap(new Date(), null, new Date(), new Date())).toBe(false);
      expect(detectTimeOverlap(new Date(), new Date(), null, new Date())).toBe(false);
      expect(detectTimeOverlap(new Date(), new Date(), new Date(), null)).toBe(false);
    });
  });

  describe('validateNoOverlap()', () => {
    const existingAppointments = [
      {
        id: 1,
        startAt: '2024-01-01T10:00:00Z',
        endAt: '2024-01-01T11:00:00Z',
        status: 'CONFIRMED',
      },
      {
        id: 2,
        startAt: '2024-01-01T14:00:00Z',
        endAt: '2024-01-01T15:00:00Z',
        status: 'CONFIRMED',
      },
    ];

    it('debe validar que no hay solapamiento con appointments existentes', () => {
      const startAt = new Date('2024-01-01T12:00:00Z');
      const endAt = new Date('2024-01-01T13:00:00Z');

      const result = validateNoOverlap(startAt, endAt, existingAppointments);
      expect(result.hasConflict).toBe(false);
      expect(result.conflictingAppointment).toBeNull();
    });

    it('debe detectar solapamiento y retornar el appointment conflictivo', () => {
      const startAt = new Date('2024-01-01T10:30:00Z');
      const endAt = new Date('2024-01-01T11:30:00Z');

      const result = validateNoOverlap(startAt, endAt, existingAppointments);
      expect(result.hasConflict).toBe(true);
      expect(result.conflictingAppointment).toEqual(existingAppointments[0]);
      expect(result.message).toContain('ocupado');
    });

    it('debe excluir appointments cancelados de la validación', () => {
      const appointmentsWithCancelled = [
        ...existingAppointments,
        {
          id: 3,
          startAt: '2024-01-01T12:00:00Z',
          endAt: '2024-01-01T13:00:00Z',
          status: 'CANCELLED',
        },
      ];

      const startAt = new Date('2024-01-01T12:00:00Z');
      const endAt = new Date('2024-01-01T13:00:00Z');

      const result = validateNoOverlap(startAt, endAt, appointmentsWithCancelled, {
        excludeStatuses: ['CANCELLED'],
      });
      expect(result.hasConflict).toBe(false);
    });

    it('debe excluir un appointment específico (para edición)', () => {
      const startAt = new Date('2024-01-01T10:00:00Z');
      const endAt = new Date('2024-01-01T11:00:00Z');

      const result = validateNoOverlap(startAt, endAt, existingAppointments, {
        excludeAppointmentId: 1,
      });
      expect(result.hasConflict).toBe(false);
    });

    it('no detecta solapamiento cuando end < start (rangos inválidos)', () => {
      const startAt = new Date('2024-01-01T11:00:00Z');
      const endAt = new Date('2024-01-01T10:00:00Z');

      const result = validateNoOverlap(startAt, endAt, existingAppointments);
      expect(result.hasConflict).toBe(false);
    });
  });

  describe('validateWithinAvailableSlots()', () => {
    const availableSlots = [
      { startTime: '09:00', endTime: '12:00' },
      { startTime: '14:00', endTime: '18:00' },
    ];

    it('debe validar que el appointment está dentro de un slot disponible', () => {
      // Usar hora local para que toTimeString().slice(0,5) coincida con slot.startTime
      const startAt = new Date(2024, 0, 1, 9, 0, 0);
      const endAt = new Date(2024, 0, 1, 10, 0, 0);

      const result = validateWithinAvailableSlots(startAt, endAt, availableSlots);
      expect(result.isValid).toBe(true);
      expect(result.message).toBe('');
    });

    it('debe detectar cuando el appointment está fuera de los slots disponibles', () => {
      const startAt = new Date('2024-01-01T13:00:00Z');
      const endAt = new Date('2024-01-01T13:30:00Z');

      const result = validateWithinAvailableSlots(startAt, endAt, availableSlots);
      expect(result.isValid).toBe(false);
      expect(result.message).toContain('no está disponible');
    });

    it('debe detectar cuando el appointment se extiende fuera del slot', () => {
      const startAt = new Date('2024-01-01T11:00:00Z');
      const endAt = new Date('2024-01-01T13:00:00Z');

      const result = validateWithinAvailableSlots(startAt, endAt, availableSlots);
      expect(result.isValid).toBe(false);
    });
  });

  describe('validateAppointment()', () => {
    const existingAppointments = [
      {
        id: 1,
        startAt: '2024-01-01T10:00:00Z',
        endAt: '2024-01-01T11:00:00Z',
        status: 'CONFIRMED',
      },
    ];

    const availableSlots = [
      { startTime: '09:00', endTime: '12:00' },
    ];

    it('debe validar un appointment válido', () => {
      const newAppointment = {
        startAt: new Date(2024, 0, 1, 9, 0, 0),
        endAt: new Date(2024, 0, 1, 10, 0, 0),
      };

      const result = validateAppointment(
        newAppointment,
        existingAppointments,
        availableSlots,
        { preventPastAppointments: false }
      );
      expect(result.isValid).toBe(true);
      expect(result.errors).toHaveLength(0);
    });

    it('debe detectar múltiples errores', () => {
      const newAppointment = {
        startAt: new Date('2024-01-01T10:30:00Z'),
        endAt: new Date('2024-01-01T13:00:00Z'),
      };

      const result = validateAppointment(
        newAppointment,
        existingAppointments,
        availableSlots,
        { preventPastAppointments: false }
      );
      expect(result.isValid).toBe(false);
      expect(result.errors.length).toBeGreaterThan(0);
    });

    it('debe prevenir appointments en el pasado', () => {
      const pastDate = new Date();
      pastDate.setDate(pastDate.getDate() - 1);

      const newAppointment = {
        startAt: pastDate,
        endAt: new Date(pastDate.getTime() + 60 * 60 * 1000),
      };

      const result = validateAppointment(
        newAppointment,
        existingAppointments,
        availableSlots,
        { preventPastAppointments: true }
      );
      expect(result.isValid).toBe(false);
      expect(result.errors).toContain('No se pueden crear turnos en el pasado.');
    });

    it('debe permitir appointments en el pasado si preventPastAppointments es false', () => {
      const pastDate = new Date();
      pastDate.setDate(pastDate.getDate() - 1);

      const newAppointment = {
        startAt: pastDate,
        endAt: new Date(pastDate.getTime() + 60 * 60 * 1000),
      };

      const result = validateAppointment(
        newAppointment,
        existingAppointments,
        availableSlots,
        { preventPastAppointments: false }
      );
      // No debe tener error de "pasado" (pero puede tener otros errores)
      expect(result.errors).not.toContain('No se pueden crear turnos en el pasado.');
    });

    it('debe retornar el appointment conflictivo cuando hay solapamiento', () => {
      const newAppointment = {
        startAt: new Date('2024-01-01T10:30:00Z'),
        endAt: new Date('2024-01-01T11:30:00Z'),
      };

      const result = validateAppointment(
        newAppointment,
        existingAppointments,
        availableSlots,
        { preventPastAppointments: false }
      );
      expect(result.isValid).toBe(false);
      expect(result.conflictingAppointment).toEqual(existingAppointments[0]);
    });

    it('debe validar sin availableSlots si validateAvailableSlots es false', () => {
      const newAppointment = {
        startAt: new Date('2024-01-01T13:00:00Z'),
        endAt: new Date('2024-01-01T14:00:00Z'),
      };

      const result = validateAppointment(
        newAppointment,
        existingAppointments,
        availableSlots,
        { validateAvailableSlots: false, preventPastAppointments: false }
      );
      expect(result.errors.some(e => e.includes('no está disponible'))).toBe(false);
    });
  });
});


