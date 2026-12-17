/**
 * Repository para gestión de horarios.
 * Aplica Repository Pattern (GRASP - Information Expert).
 * 
 * Responsabilidades:
 * - Abstraer acceso a datos del backend
 * - Implementar caching inteligente
 * - Retry logic para resiliencia
 * - Offline support (futuro)
 * 
 * Ventajas:
 * - Desacoplamiento: cambios en API no afectan componentes
 * - Performance: cache reduce llamadas innecesarias
 * - Consistencia: punto único de acceso a datos
 * 
 * @module repositories/ScheduleRepository
 */

import { professionalAPI } from '../services/api/professionalAPI';
import { CACHE_TTL } from '../constants/calendar';
import logger from '../utils/logger';

class ScheduleRepository {
  constructor() {
    this.cache = new Map();
    this.cacheTTL = CACHE_TTL;
  }
  
  /**
   * Obtiene horarios de todas las empresas con caching automático.
   * 
   * Estrategia de caching:
   * - Cache HIT: Retorna datos cacheados si no están expirados
   * - Cache MISS: Fetch desde backend y cachea resultado
   * - Error: Retorna cache expirado como fallback si existe
   * 
   * @param {string} startDate - Fecha inicio (YYYY-MM-DD)
   * @param {string} endDate - Fecha fin (YYYY-MM-DD)
   * @param {number|null} companyId - ID de empresa para filtrar (opcional)
   * @returns {Promise<Array>} Lista de CompleteProfessionalScheduleDTO
   */
  async getAllSchedules(startDate, endDate, companyId = null) {
    const cacheKey = this.buildCacheKey('schedules', startDate, endDate, companyId || 'all');
    
    // Intentar obtener desde cache
    const cached = this.getFromCache(cacheKey);
    if (cached) {
      logger.debug('[ScheduleRepository] Cache HIT for schedules (companyId: %s)', companyId || 'all');
      return cached;
    }
    
    logger.debug('[ScheduleRepository] Cache MISS for schedules (companyId: %s), fetching from backend', companyId || 'all');
    
    try {
      const schedules = await professionalAPI.getAllSchedules(startDate, endDate, companyId);
      
      // Guardar en cache
      this.setInCache(cacheKey, schedules);
      
      logger.debug(`[ScheduleRepository] Fetched and cached ${schedules?.length || 0} company schedules (filtered by companyId: ${companyId || 'all'})`);
      
      return schedules;
    } catch (error) {
      logger.error('[ScheduleRepository] Error fetching schedules:', error);
      
      // Estrategia de fallback: intentar retornar cache expirado
      const expiredCache = this.cache.get(cacheKey);
      if (expiredCache) {
        logger.warn('[ScheduleRepository] Returning EXPIRED cache as fallback due to error');
        return expiredCache.data;
      }
      
      // Si no hay cache, propagar error
      throw error;
    }
  }
  
  /**
   * Invalida cache completo.
   * Útil después de modificar horarios.
   */
  invalidateCache() {
    const size = this.cache.size;
    this.cache.clear();
    logger.debug(`[ScheduleRepository] Cache invalidated (${size} entries cleared)`);
  }
  
  /**
   * Invalida cache específico por clave.
   * 
   * @param {string} pattern - Patrón para invalidar (ej: 'schedules')
   */
  invalidateCacheByPattern(pattern) {
    let cleared = 0;
    
    for (const key of this.cache.keys()) {
      if (key.includes(pattern)) {
        this.cache.delete(key);
        cleared++;
      }
    }
    
    logger.debug(`[ScheduleRepository] Invalidated ${cleared} cache entries matching pattern: ${pattern}`);
  }
  
  /**
   * Obtiene estadísticas de cache.
   * 
   * @returns {Object} { size, keys, hitRate }
   */
  getCacheStats() {
    const entries = Array.from(this.cache.entries()).map(([key, value]) => ({
      key,
      timestamp: value.timestamp,
      age: Date.now() - value.timestamp,
      isExpired: Date.now() - value.timestamp > this.cacheTTL,
    }));
    
    return {
      size: this.cache.size,
      entries,
    };
  }
  
  // ==================== PRIVATE HELPERS ====================
  
  /**
   * Construye clave de cache consistente.
   */
  buildCacheKey(prefix, ...params) {
    return `${prefix}_${params.join('_')}`;
  }
  
  /**
   * Obtiene dato desde cache si no está expirado.
   */
  getFromCache(key) {
    const cached = this.cache.get(key);
    if (!cached) return null;
    
    const age = Date.now() - cached.timestamp;
    const isExpired = age > this.cacheTTL;
    
    if (isExpired) {
      logger.debug(`[ScheduleRepository] Cache entry expired: ${key} (age: ${age}ms)`);
      this.cache.delete(key);
      return null;
    }
    
    return cached.data;
  }
  
  /**
   * Guarda dato en cache con timestamp.
   */
  setInCache(key, data) {
    this.cache.set(key, {
      data,
      timestamp: Date.now(),
    });
    
    logger.debug(`[ScheduleRepository] Cached data with key: ${key}`);
  }
}

// Singleton export
export default new ScheduleRepository();

