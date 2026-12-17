/**
 * Custom Hook para gestión unificada de horarios.
 * Aplica Hook Pattern (React best practice).
 * 
 * Encapsula toda la lógica compleja de:
 * - Carga de datos desde múltiples fuentes
 * - Transformación y validación
 * - Aplicación de reglas de negocio
 * - Estado de loading y errores
 * 
 * Ventajas:
 * - Reutilizable en múltiples vistas
 * - Testeable independientemente del componente
 * - Separa lógica de presentación
 * 
 * @module hooks/useUnifiedSchedule
 */

import { useState, useEffect, useMemo, useCallback } from 'react';
import scheduleService from '../services/ScheduleService';
import scheduleRepository from '../repositories/ScheduleRepository';
import { loadAllAppointmentsCoordinated } from '../utils/appointmentLoaders';
import { getDefaultDateRange } from '../utils/dateHelpers';
import { DEFAULT_PAST_MONTHS, DEFAULT_FUTURE_MONTHS } from '../constants/calendar';
import logger from '../utils/logger';

/**
 * Hook para gestión unificada de horarios.
 * 
 * @param {Object} params
 * @param {Function} params.loadProfessionalAppointments - Función de contexto
 * @param {Function} params.loadClientAppointments - Función de contexto
 * @param {Array} params.professionalAppointments - Appointments como profesional
 * @param {Array} params.clientAppointments - Appointments como cliente
 * @param {Array} params.scheduleExceptions - Excepciones de horario
 * @param {Array} params.schedule - Schedule propio del profesional
 * @param {number|null} params.companyId - ID de empresa actual para filtrar (opcional)
 * @returns {Object} Estado y funciones del hook
 */
export const useUnifiedSchedule = ({
  loadProfessionalAppointments,
  loadClientAppointments,
  professionalAppointments,
  clientAppointments,
  scheduleExceptions,
  schedule,
  companyId = null, // NUEVO: Filtro por empresa
}) => {
  // ==================== STATE ====================
  
  const [allCompanySchedules, setAllCompanySchedules] = useState([]);
  const [loadingSchedules, setLoadingSchedules] = useState(true);
  const [loadingAppointments, setLoadingAppointments] = useState(true);
  const [scheduleFilter, setScheduleFilter] = useState('all');
  const [error, setError] = useState(null);
  
  // ==================== COMPUTED VALUES ====================
  
  /**
   * Rango de fechas para búsqueda.
   * Memoizado para evitar recalcular en cada render.
   */
  const dateRange = useMemo(() => {
    return getDefaultDateRange(DEFAULT_PAST_MONTHS, DEFAULT_FUTURE_MONTHS);
  }, []);
  
  // ==================== CALLBACKS ====================
  
  /**
   * Carga appointments desde ambos contextos de forma coordinada.
   * Pasa el rango de fechas del hook a los contextos.
   */
  const loadAppointments = useCallback(async () => {
    logger.debug('[useUnifiedSchedule] Loading appointments with date range', {
      startDate: dateRange.startStr,
      endDate: dateRange.endStr
    });
    setLoadingAppointments(true);
    
    try {
      //  FIX: Pasar rango de fechas a los contextos
      await Promise.all([
        loadProfessionalAppointments(dateRange.start, dateRange.end),
        loadClientAppointments && loadClientAppointments(dateRange.start, dateRange.end)
      ].filter(Boolean));
      
      logger.debug('[useUnifiedSchedule] Appointments loaded successfully');
    } catch (err) {
      logger.error('[useUnifiedSchedule] Error loading appointments:', err);
    } finally {
      setLoadingAppointments(false);
    }
  }, [loadProfessionalAppointments, loadClientAppointments, dateRange]);
  
  /**
   * Carga horarios de todas las empresas.
   * Usa repository con caching automático.
   * Si hay companyId, filtra solo esa empresa.
   */
  const loadSchedules = useCallback(async () => {
    logger.debug('[useUnifiedSchedule] Loading company schedules (companyId filter: %s)', companyId || 'all');
    setLoadingSchedules(true);
    setError(null);
    
    try {
      const schedules = await scheduleRepository.getAllSchedules(
        dateRange.startStr,
        dateRange.endStr,
        companyId // NUEVO: Pasar companyId para filtrar
      );
      
      setAllCompanySchedules(schedules || []);
    } catch (err) {
      logger.error('[useUnifiedSchedule] Error loading schedules:', err);
      setError(err);
      setAllCompanySchedules([]);
    } finally {
      setLoadingSchedules(false);
    }
  }, [dateRange, companyId]); // NUEVO: Agregar companyId como dependencia
  
  /**
   * Recarga todos los datos (appointments + schedules).
   * Invalida cache para forzar refresh.
   */
  const reload = useCallback(() => {
    logger.debug('[useUnifiedSchedule] Reloading all data');
    
    // Invalidar cache
    scheduleRepository.invalidateCache();
    
    // Recargar
    loadAppointments();
    loadSchedules();
  }, [loadAppointments, loadSchedules]);
  
  // ==================== EFFECTS ====================
  
  /**
   * Cargar datos al montar el componente.
   */
  useEffect(() => {
    loadAppointments();
    loadSchedules();
  }, [loadAppointments, loadSchedules]);
  
  // ==================== COMPUTED APPOINTMENTS ====================
  
  /**
   * Appointments unificados procesados.
   * 
   * Pipeline completo:
   * 1. Genera slots desde company schedules
   * 2. Combina appointments reales
   * 3. Aplica filtro
   * 4. Aplica excepciones
   * 5. Valida
   * 6. Filtra cancelados
   */
  const appointments = useMemo(() => {
    // Esperar a que termine de cargar
    if (loadingSchedules || loadingAppointments) {
      logger.debug('[useUnifiedSchedule] Still loading, returning empty appointments');
      return [];
    }
    
    logger.debug('[useUnifiedSchedule] Computing unified appointments');
    
    return scheduleService.getUnifiedAppointments({
      companySchedules: allCompanySchedules,
      professionalAppointments,
      clientAppointments,
      scheduleExceptions,
      filter: scheduleFilter,
      startDate: dateRange.start,
      endDate: dateRange.end,
    });
  }, [
    allCompanySchedules,
    professionalAppointments,
    clientAppointments,
    scheduleExceptions,
    scheduleFilter,
    dateRange,
    loadingSchedules,
    loadingAppointments,
  ]);
  
  /**
   * Availability formateado para el calendario.
   */
  const availability = useMemo(() => {
    logger.debug('[useUnifiedSchedule] Computing availability');
    
    return scheduleService.formatAvailability(schedule, allCompanySchedules);
  }, [schedule, allCompanySchedules]);
  
  /**
   * Schedule formateado para AdvancedCalendar.
   * Convierte array a objeto { weekday: { start, end } }
   */
  const scheduleFormatted = useMemo(() => {
    return scheduleService.formatScheduleForCalendar(availability);
  }, [availability]);
  
  // ==================== RETURN ====================
  
  return {
    // Datos procesados
    appointments,
    availability,
    scheduleFormatted,
    
    // Filtros
    scheduleFilter,
    setScheduleFilter,
    
    // Estado
    loading: loadingSchedules || loadingAppointments,
    loadingSchedules,
    loadingAppointments,
    error,
    
    // Acciones
    reload,
    loadAppointments,
    loadSchedules,
    
    // Metadata
    dateRange,
    allCompanySchedules,
  };
};

export default useUnifiedSchedule;

