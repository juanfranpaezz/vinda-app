/**
 * Tests unitarios para optimisticUpdates.js
 * 
 * Cubre:
 * - generateTempId()
 * - isTempId()
 * - createOptimisticObject()
 * - replaceOptimisticItem()
 * - removeOptimisticItem()
 * - findOptimisticItem()
 */

import { describe, it, expect } from 'vitest';
import {
  generateTempId,
  isTempId,
  createOptimisticObject,
  replaceOptimisticItem,
  removeOptimisticItem,
  findOptimisticItem,
} from '../optimisticUpdates';

describe('optimisticUpdates', () => {
  describe('generateTempId()', () => {
    it('debe generar un ID temporal único', () => {
      const id1 = generateTempId();
      const id2 = generateTempId();

      expect(id1).toMatch(/^temp-\d+-[a-z0-9]+$/);
      expect(id2).toMatch(/^temp-\d+-[a-z0-9]+$/);
      expect(id1).not.toBe(id2);
    });

    it('debe generar IDs con prefijo "temp-"', () => {
      const id = generateTempId();
      expect(id.startsWith('temp-')).toBe(true);
    });
  });

  describe('isTempId()', () => {
    it('debe identificar IDs temporales correctamente', () => {
      expect(isTempId('temp-1234567890-abc123')).toBe(true);
      expect(isTempId('temp-1234567890-xyz789')).toBe(true);
    });

    it('debe retornar false para IDs normales', () => {
      expect(isTempId('1')).toBe(false);
      expect(isTempId('appointment-123')).toBe(false);
      expect(isTempId('123')).toBe(false);
    });

    it('debe retornar false para valores no-string', () => {
      expect(isTempId(123)).toBe(false);
      expect(isTempId(null)).toBe(false);
      expect(isTempId(undefined)).toBe(false);
    });
  });

  describe('createOptimisticObject()', () => {
    it('debe crear un objeto optimista con _tempId y _isOptimistic', () => {
      const data = { id: 1, name: 'Test' };
      const optimistic = createOptimisticObject(data);

      expect(optimistic).toHaveProperty('_tempId');
      expect(optimistic).toHaveProperty('_isOptimistic', true);
      expect(optimistic.id).toBe(optimistic._tempId);
      expect(optimistic.name).toBe('Test');
      expect(optimistic.createdAt).toBeDefined();
    });

    it('debe preservar todas las propiedades del objeto original', () => {
      const data = {
        id: 1,
        startAt: '2024-01-01T10:00:00Z',
        ClientName: 'Cliente Test',
        status: 'PENDING',
      };
      const optimistic = createOptimisticObject(data);

      expect(optimistic.id).toBe(optimistic._tempId);
      expect(optimistic.startAt).toBe(data.startAt);
      expect(optimistic.ClientName).toBe(data.ClientName);
      expect(optimistic.status).toBe(data.status);
    });
  });

  describe('replaceOptimisticItem()', () => {
    it('debe reemplazar un elemento optimista con el elemento real', () => {
      const tempId = generateTempId();
      const items = [
        { id: 1, name: 'Item 1' },
        { _tempId: tempId, _isOptimistic: true, name: 'Item Optimistic' },
        { id: 3, name: 'Item 3' },
      ];
      const newItem = { id: 2, name: 'Item Real' };

      const result = replaceOptimisticItem(items, newItem, tempId);

      expect(result).toHaveLength(3);
      expect(result[1].name).toBe('Item Real');
      expect(result[1].id).toBe(2);
      expect(result[1]._tempId).toBeUndefined();
      expect(result[1]._isOptimistic).toBeUndefined();
    });

    it('debe agregar el item real al final si no encuentra el tempId', () => {
      const items = [
        { id: 1, name: 'Item 1' },
        { id: 2, name: 'Item 2' },
      ];
      const newItem = { id: 3, name: 'Item 3' };

      const result = replaceOptimisticItem(items, newItem, 'temp-nonexistent');

      expect(result).toHaveLength(3);
      expect(result[2]).toEqual(newItem);
    });

    it('debe manejar arrays vacíos agregando el item real', () => {
      const realItem = { id: 1, name: 'Item' };
      const result = replaceOptimisticItem([], realItem, 'temp-123');
      expect(result).toHaveLength(1);
      expect(result[0]).toEqual(realItem);
    });
  });

  describe('removeOptimisticItem()', () => {
    it('debe remover un elemento optimista del array', () => {
      const tempId = generateTempId();
      const items = [
        { id: 1, name: 'Item 1' },
        { _tempId: tempId, _isOptimistic: true, name: 'Item Optimistic' },
        { id: 3, name: 'Item 3' },
      ];

      const result = removeOptimisticItem(items, tempId);

      expect(result).toHaveLength(2);
      expect(result.find(item => item._tempId === tempId)).toBeUndefined();
    });

    it('debe retornar el array sin cambios si no encuentra el tempId', () => {
      const items = [
        { id: 1, name: 'Item 1' },
        { id: 2, name: 'Item 2' },
      ];

      const result = removeOptimisticItem(items, 'temp-nonexistent');

      expect(result).toEqual(items);
    });

    it('debe manejar arrays vacíos', () => {
      const result = removeOptimisticItem([], 'temp-123');
      expect(result).toHaveLength(0);
    });
  });

  describe('findOptimisticItem()', () => {
    it('debe encontrar un elemento optimista por su tempId', () => {
      const tempId = generateTempId();
      const items = [
        { id: 1, name: 'Item 1' },
        { _tempId: tempId, _isOptimistic: true, name: 'Item Optimistic' },
        { id: 3, name: 'Item 3' },
      ];

      const result = findOptimisticItem(items, tempId);

      expect(result).toBeDefined();
      expect(result._tempId).toBe(tempId);
      expect(result.name).toBe('Item Optimistic');
    });

    it('debe retornar null si no encuentra el tempId', () => {
      const items = [
        { id: 1, name: 'Item 1' },
        { id: 2, name: 'Item 2' },
      ];

      const result = findOptimisticItem(items, 'temp-nonexistent');

      expect(result).toBeNull();
    });

    it('debe manejar arrays vacíos', () => {
      const result = findOptimisticItem([], 'temp-123');
      expect(result).toBeNull();
    });
  });

  describe('Integración: Flujo completo de optimistic update', () => {
    it('debe crear, encontrar y reemplazar un elemento optimista', () => {
      const data = { id: 1, name: 'Test Appointment' };
      const optimistic = createOptimisticObject(data);
      const tempId = optimistic._tempId;

      expect(isTempId(tempId)).toBe(true);
      expect(optimistic._isOptimistic).toBe(true);

      let items = [{ id: 0, name: 'Existing' }, optimistic];

      const found = findOptimisticItem(items, tempId);
      expect(found).toBeDefined();

      const realItem = { id: 1, name: 'Test Appointment', status: 'CONFIRMED' };
      items = replaceOptimisticItem(items, realItem, tempId);

      expect(items).toHaveLength(2);
      expect(items[1]._tempId).toBeUndefined();
      expect(items[1].status).toBe('CONFIRMED');
    });

    it('debe crear, encontrar y remover un elemento optimista (rollback)', () => {
      // 1. Crear elemento optimista
      const data = { id: 1, name: 'Test Appointment' };
      const optimistic = createOptimisticObject(data);
      const tempId = optimistic._tempId;

      // 2. Agregar a array
      let items = [{ id: 0, name: 'Existing' }, optimistic];

      // 3. Rollback: remover elemento optimista
      items = removeOptimisticItem(items, tempId);

      expect(items).toHaveLength(1);
      expect(items.find(item => item._tempId === tempId)).toBeUndefined();
    });
  });
});


