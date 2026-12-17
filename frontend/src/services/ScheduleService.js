/**
 * Servicio unificado para gestión de horarios.
 * Aplica Facade Pattern (GOF) para ocultar complejidad.
 * 
 * Responsabilidades (SRP):
 * - Coordinar transformación de datos
 * - Aplicar reglas de negocio (excepciones, filtros)
 * - Validar datos
 * - Exponer API simple al componente
 * 
 * @module services/ScheduleService
 */

import { generateScheduleAppointments } from '../utils/scheduleGenerators';
import { combineAndDeduplicateAppointments } from '../utils/appointmentLoaders';
import { applyScheduleExceptions, filterActiveExceptions } from '../utils/scheduleExceptionHandler';
import { applyFilter } from '../strategies/scheduleFilterStrategies';
import { validateAppointment, validateDateRange } from '../utils/scheduleValidators';
import logger from '../utils/logger';

class ScheduleService {
  /**
   * Obtiene appointments unificados aplicando todas las reglas de negocio.
   * 
   *  NUEVO FLUJO: Backend envía TODOS los appointments (disponibles + reservados)
   * en companySchedules.appointments. NO usar professionalAppointments ni clientAppointments
   * porque causan duplicados (son datos viejos/legacy).
   * 
   * Pipeline de procesamiento:
   * 1. Validar rango de fechas
   * 2. Obtener appointments desde companySchedules (ya incluyen TODO)
   * 3. Aplicar estrategia de filtrado
   * 4. Aplicar excepciones de horario
   * 5. Validar y filtrar appointments inválidos
   * 6. Filtrar cancelados
   * 
   * @param {Object} params
   * @param {Array} params.companySchedules - Horarios de empresas (CompleteProfessionalScheduleDTO[])
   * @param {Array} params.professionalAppointments - IGNORADO (legacy, causan duplicados)
   * @param {Array} params.clientAppointments - IGNORADO (legacy, causan duplicados)
   * @param {Array} params.scheduleExceptions - Excepciones de horario
   * @param {string} params.filter - Filtro ('all' | 'available' | 'booked')
   * @param {Date} params.startDate - Rango inicio
   * @param {Date} params.endDate - Rango fin
   * @returns {Array} Appointments procesados y listos para mostrar
   */
  getUnifiedAppointments({
    companySchedules,
    professionalAppointments,
    clientAppointments,
    scheduleExceptions,
    filter,
    startDate,
    endDate,
  }) {
    logger.debug('[ScheduleService] Starting unified appointments processing');
    
    // 1. Validar rango de fechas
    const dateValidation = validateDateRange(startDate, endDate);
    if (!dateValidation.isValid) {
      logger.error('[ScheduleService] Invalid date range:', dateValidation.errors);
      return [];
    }
    
    // 2. Obtener appointments desde companySchedules (backend ya envía TODO)
    const allAppointments = generateScheduleAppointments(
      companySchedules,
      startDate,
      endDate
    );
    
    logger.debug(`[ScheduleService] Backend appointments: ${allAppointments.length}`);
    logger.debug(`[ScheduleService] IGNORING professionalAppointments (${professionalAppointments?.length || 0}) - causan duplicados`);
    logger.debug(`[ScheduleService] IGNORING clientAppointments (${clientAppointments?.length || 0}) - causan duplicados`);
    
    // 3. Aplicar estrategia de filtrado (NO combinar con realAppointments)
    let filteredAppointments = applyFilter(
      filter,
      allAppointments,
      [] // Pasar array vacío para realAppointments (no usarlos)
    );
    
    logger.debug(`[ScheduleService] After filter '${filter}': ${filteredAppointments.length} appointments`);
    
    // 4. Aplicar excepciones de horario (solo las activas en el rango)
    const activeExceptions = filterActiveExceptions(scheduleExceptions, startDate, endDate);
    filteredAppointments = applyScheduleExceptions(filteredAppointments, activeExceptions);
    
    logger.debug(`[ScheduleService] After exceptions: ${filteredAppointments.length} appointments`);
    
    // 5. Validar y filtrar appointments inválidos
    const validAppointments = filteredAppointments.filter((apt) => {
      const validation = validateAppointment(apt);
      if (!validation.isValid) {
        logger.warn('[ScheduleService] Filtering out invalid appointment:', {
          id: apt.id,
          errors: validation.errors,
        });
        return false;
      }
      return true;
    });
    
    logger.debug(`[ScheduleService] After validation: ${validAppointments.length} appointments`);
    
    // 6. Filtrar cancelados
    const finalAppointments = validAppointments.filter(
      (apt) => apt.status !== 'CANCELLED'
    );
    
    logger.debug(`[ScheduleService] Final result: ${finalAppointments.length} appointments`);
    
    return finalAppointments;
  }
  
  /**
   * Formatea availability para el calendario.
   * 
   * Combina:
   * - Schedule propio del profesional
   * - Rango completo si tiene company schedules (para mostrar todos los eventos)
   * 
   * @param {Array} schedule - Schedule propio del profesional
   * @param {Array} companySchedules - Horarios de empresas
   * @returns {Array} Availability formateado para AdvancedCalendar
   */
  formatAvailability(schedule, companySchedules) {
    const availability = [];
    
    // Agregar schedule propio activo
    if (Array.isArray(schedule) && schedule.length > 0) {
      schedule
        .filter((s) => s.isActive)
        .forEach((s) => {
          availability.push({
            weekday: s.weekday,
            startTime: s.startTime,
            endTime: s.endTime,
          });
        });
      
      logger.debug(`[ScheduleService] Added ${schedule.length} professional schedule entries`);
    }
    
    // Si hay companySchedules, agregar rango completo (00:00-23:59 todos los días)
    // Esto permite que el calendario muestre appointments en cualquier horario
    if (companySchedules && companySchedules.length > 0) {
      logger.debug('[ScheduleService] Adding full-day availability for all company schedules');
      
      for (let day = 1; day <= 7; day++) {
        availability.push({
          weekday: day,
          startTime: '00:00',
          endTime: '23:59',
        });
      }
    }
    
    logger.debug(`[ScheduleService] Total availability entries: ${availability.length}`);
    
    return availability;
  }
  
  /**
   * Convierte availability a formato de calendario (objeto con keys por weekday).
   * 
   * @param {Array} availability - Array de availability
   * @returns {Object} Objeto con estructura { weekday: { start, end } }
   */
  formatScheduleForCalendar(availability) {
    const formatted = {};
    
    if (Array.isArray(availability) && availability.length > 0) {
      availability.forEach((av) => {
        formatted[av.weekday] = {
          start: av.startTime,
          end: av.endTime,
        };
      });
    }
    
    return formatted;
  }
}

// Singleton export
export default new ScheduleService();

