/**
 * Utility para validar companyId en requests del frontend.
 * Previene que el frontend envíe requests con companyId que no coincide con el contexto actual.
 * 
 *  MEJORADO: Validación de consistencia entre contexto actual y requests
 */

import logger from './logger';

/**
 * Valida que el companyId del request coincida con el contexto actual.
 * 
 * @param {number|string} requestCompanyId - CompanyId del request
 * @param {Object} currentCompany - Objeto currentCompany del AuthContext
 * @param {string} endpoint - Endpoint del request (para logging)
 * @returns {boolean} - true si es válido, false si no
 * @throws {Error} - Si el companyId no coincide y es crítico
 */
export const validateCompanyId = (requestCompanyId, currentCompany, endpoint = '') => {
  // Si no hay companyId en el request, no validar (puede ser un request que no requiere empresa)
  if (!requestCompanyId) {
    return true;
  }

  // Si no hay contexto actual, no validar (puede ser un request público o inicial)
  if (!currentCompany || !currentCompany.companyId) {
    logger.warn('[companyValidation] No hay contexto actual, saltando validación', {
      requestCompanyId,
      endpoint
    });
    return true;
  }

  // Convertir a número para comparación
  const requestId = typeof requestCompanyId === 'string' 
    ? parseInt(requestCompanyId, 10) 
    : requestCompanyId;
  const currentId = typeof currentCompany.companyId === 'string'
    ? parseInt(currentCompany.companyId, 10)
    : currentCompany.companyId;

  // Validar que coincidan
  if (requestId !== currentId) {
    logger.error('[companyValidation] companyId del request no coincide con contexto actual', {
      requestCompanyId: requestId,
      currentCompanyId: currentId,
      endpoint,
      currentCompanyName: currentCompany.companyName
    });
    
    // Lanzar error para que el componente pueda manejarlo
    throw new Error(
      `El companyId del request (${requestId}) no coincide con el contexto actual (${currentId}). ` +
      `Por favor, actualiza el contexto antes de hacer este request.`
    );
  }

  return true;
};

/**
 * Valida y normaliza companyId para requests.
 * Si no se proporciona companyId, usa el del contexto actual.
 * 
 * @param {number|string|null|undefined} requestCompanyId - CompanyId del request (opcional)
 * @param {Object} currentCompany - Objeto currentCompany del AuthContext
 * @param {string} endpoint - Endpoint del request (para logging)
 * @returns {number|null} - CompanyId normalizado o null si no se puede determinar
 */
export const normalizeCompanyId = (requestCompanyId, currentCompany, endpoint = '') => {
  // Si se proporciona companyId explícitamente, validarlo
  if (requestCompanyId !== null && requestCompanyId !== undefined) {
    validateCompanyId(requestCompanyId, currentCompany, endpoint);
    return typeof requestCompanyId === 'string' 
      ? parseInt(requestCompanyId, 10) 
      : requestCompanyId;
  }

  // Si no se proporciona, usar el del contexto actual
  if (currentCompany && currentCompany.companyId) {
    const companyId = typeof currentCompany.companyId === 'string'
      ? parseInt(currentCompany.companyId, 10)
      : currentCompany.companyId;
    
    logger.info('[companyValidation] Usando companyId del contexto actual', {
      companyId,
      endpoint
    });
    
    return companyId;
  }

  // Si no hay contexto, retornar null (el backend deberá validar)
  logger.warn('[companyValidation] No hay companyId disponible', {
    endpoint
  });
  
  return null;
};

/**
 * Wrapper para requests que requieren companyId.
 * Valida y normaliza el companyId antes de hacer el request.
 * 
 * @param {Function} requestFn - Función que hace el request
 * @param {number|string|null|undefined} companyId - CompanyId del request
 * @param {Object} currentCompany - Objeto currentCompany del AuthContext
 * @param {string} endpoint - Endpoint del request (para logging)
 * @returns {Promise} - Promise del request
 */
export const withCompanyValidation = async (requestFn, companyId, currentCompany, endpoint = '') => {
  const normalizedCompanyId = normalizeCompanyId(companyId, currentCompany, endpoint);
  
  // Si el request requiere companyId pero no hay uno disponible, lanzar error
  if (normalizedCompanyId === null && companyId !== null && companyId !== undefined) {
    throw new Error(
      `El endpoint ${endpoint} requiere un companyId, pero no hay contexto de empresa disponible. ` +
      `Por favor, selecciona una empresa antes de hacer este request.`
    );
  }

  // Hacer el request con el companyId normalizado
  return await requestFn(normalizedCompanyId);
};

