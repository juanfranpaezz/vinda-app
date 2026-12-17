/**
 * Utilidades para optimistic updates.
 * 
 * Proporciona helpers para:
 * - Generar IDs temporales
 * - Crear objetos temporales con flags
 * - Manejar rollback
 * 
 * @module optimisticUpdates
 */

/**
 * Genera un ID temporal único para optimistic updates.
 * 
 * Formato: `temp-${timestamp}-${random}`
 * 
 * @returns {string} ID temporal único
 * 
 * @example
 * const tempId = generateTempId();
 * // → "temp-1703952000000-abc123"
 */
export const generateTempId = () => {
  const timestamp = Date.now();
  const random = Math.random().toString(36).substring(2, 9);
  return `temp-${timestamp}-${random}`;
};

/**
 * Verifica si un ID es temporal (generado para optimistic update).
 * 
 * @param {string|number} id - ID a verificar
 * @returns {boolean} true si es un ID temporal
 * 
 * @example
 * isTempId('temp-1703952000000-abc123'); // → true
 * isTempId(123); // → false
 */
export const isTempId = (id) => {
  if (!id) return false;
  return String(id).startsWith('temp-');
};

/**
 * Crea un objeto temporal para optimistic update.
 * 
 * Agrega flags `_isOptimistic` y `_tempId` para identificar objetos temporales.
 * 
 * @param {Object} data - Datos del objeto
 * @param {string} [tempId] - ID temporal (se genera si no se proporciona)
 * @returns {Object} Objeto con flags de optimistic update
 * 
 * @example
 * const tempAppointment = createOptimisticObject({
 *   startAt: '2024-12-30T10:00:00Z',
 *   endAt: '2024-12-30T11:00:00Z',
 *   status: 'PENDING',
 * });
 * // → { startAt: '...', endAt: '...', status: 'PENDING', _isOptimistic: true, _tempId: 'temp-...' }
 */
export const createOptimisticObject = (data, tempId = null) => {
  const id = tempId || generateTempId();
  return {
    ...data,
    id,
    _isOptimistic: true,
    _tempId: id,
    createdAt: new Date().toISOString(),
  };
};

/**
 * Reemplaza un objeto temporal con el objeto real del backend.
 * 
 * Busca el objeto temporal por `_tempId` y lo reemplaza con el objeto real.
 * 
 * @param {Array} items - Array de items (puede contener temporales)
 * @param {Object} realItem - Item real del backend
 * @param {string} [tempId] - ID temporal a buscar (se extrae de realItem si no se proporciona)
 * @returns {Array} Array con el item temporal reemplazado por el real
 * 
 * @example
 * const items = [tempAppointment, otherAppointment];
 * const realAppointment = await createAppointment(data);
 * const updated = replaceOptimisticItem(items, realAppointment);
 * // → [realAppointment, otherAppointment]
 */
export const replaceOptimisticItem = (items, realItem, tempId = null) => {
  if (!Array.isArray(items)) return items;
  
  // Si no hay tempId, buscar por _tempId en el realItem (puede venir del backend)
  const searchTempId = tempId || realItem._tempId;
  
  if (!searchTempId) {
    // Si no hay tempId, simplemente agregar el item real
    return [...items, realItem];
  }
  
  // Buscar y reemplazar el item temporal
  const index = items.findIndex(item => 
    item._tempId === searchTempId || item.id === searchTempId
  );
  
  if (index !== -1) {
    // Reemplazar el item temporal con el real
    const updated = [...items];
    updated[index] = {
      ...realItem,
      // Remover flags de optimistic update
      _isOptimistic: undefined,
      _tempId: undefined,
    };
    return updated;
  }
  
  // Si no se encuentra, agregar el item real
  return [...items, realItem];
};

/**
 * Remueve un item temporal del array (rollback).
 * 
 * @param {Array} items - Array de items
 * @param {string} tempId - ID temporal a remover
 * @returns {Array} Array sin el item temporal
 * 
 * @example
 * const items = [tempAppointment, otherAppointment];
 * const rolledBack = removeOptimisticItem(items, tempAppointment._tempId);
 * // → [otherAppointment]
 */
export const removeOptimisticItem = (items, tempId) => {
  if (!Array.isArray(items) || !tempId) return items;
  
  return items.filter(item => 
    item._tempId !== tempId && item.id !== tempId
  );
};

/**
 * Encuentra un item temporal por su ID temporal.
 * 
 * @param {Array} items - Array de items
 * @param {string} tempId - ID temporal a buscar
 * @returns {Object|null} Item temporal encontrado o null
 * 
 * @example
 * const tempAppointment = findOptimisticItem(items, tempId);
 */
export const findOptimisticItem = (items, tempId) => {
  if (!Array.isArray(items) || !tempId) return null;
  
  return items.find(item => 
    item._tempId === tempId || item.id === tempId
  ) || null;
};

