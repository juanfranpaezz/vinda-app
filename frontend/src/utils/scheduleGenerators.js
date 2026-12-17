/**
 * Generadores de appointments sintéticos desde horarios.
 * 
 *  ACTUALIZADO: Backend ahora genera TODOS los turnos (reservados + disponibles)
 * Este archivo se mantiene para compatibilidad pero ya NO genera slots sintéticos.
 * Solo clasifica los turnos que vienen del backend.
 * 
 * @module utils/scheduleGenerators
 */

import {
  DEFAULT_COMPANY_COLOR,
  AVAILABLE_SLOT_OPACITY,
  BOOKED_SLOT_OPACITY,
} from '../constants/calendar';
import {
  formatDateToISO,
  extractTime,
  extractDate,
} from './dateHelpers';
import { validateCompanySchedule, validateAppointment } from './scheduleValidators';
import logger from './logger';

/**
 *  NUEVA LÓGICA: El backend ya genera TODOS los turnos individuales.
 * Solo necesitamos formatearlos para el calendario.
 * 
 * professionalSchedules y roomScheduleAssignments son solo metadata recurrente,
 * NO deben generar slots adicionales porque ya están en appointments.
 * 
 * @param {Array} companySchedules - Array de CompleteProfessionalScheduleDTO
 * @param {Date} startDate - Fecha de inicio del rango
 * @param {Date} endDate - Fecha de fin del rango
 * @returns {Array} Array de appointments formateados
 */
export const generateScheduleAppointments = (companySchedules, startDate, endDate) => {
  if (!companySchedules || companySchedules.length === 0) {
    logger.debug('[scheduleGenerators] No company schedules to process');
    return [];
  }

  logger.debug(`[scheduleGenerators] Processing ${companySchedules.length} company schedule(s)`);
  
  const appointments = [];
  
  companySchedules.forEach((companySchedule, index) => {
    // Validar estructura
    const validation = validateCompanySchedule(companySchedule);
    if (!validation.isValid) {
      logger.error(`[scheduleGenerators] Invalid companySchedule at index ${index}:`, validation.errors);
      return; // Skip este schedule
    }
    
    if (validation.warnings.length > 0) {
      logger.warn(`[scheduleGenerators] Warnings for companySchedule at index ${index}:`, validation.warnings);
    }
    
    const companyColor = companySchedule.company?.color || DEFAULT_COMPANY_COLOR;
    const companyName = companySchedule.company?.name || 'Empresa';
    const companyId = companySchedule.company?.id || 'unknown';
    
    logger.debug(`[scheduleGenerators] Company ${companyId} (${companyName}): professionalSchedules=${companySchedule.professionalSchedules?.length || 0}, roomScheduleAssignments=${companySchedule.roomScheduleAssignments?.length || 0}, appointments=${companySchedule.appointments?.length || 0}`);
    
    //  SOLO procesar appointments (que ya incluyen TODOS los slots disponibles + reservados)
    // NO generar slots sintéticos desde professionalSchedules ni roomScheduleAssignments
    if (companySchedule.appointments && companySchedule.appointments.length > 0) {
      const formattedSlots = companySchedule.appointments
        .map(apt => formatTimeSlot(apt, companyId, companyName, companyColor))
        .filter(slot => slot !== null); // Filtrar slots inválidos
      
      appointments.push(...formattedSlots);
      logger.debug(`[scheduleGenerators] Formatted ${formattedSlots.length} appointments from backend for company ${companyId}`);
    } else {
      logger.warn(`[scheduleGenerators] No appointments found for company ${companyId}`);
    }
  });
  
  logger.debug(`[scheduleGenerators] Total appointments to display: ${appointments.length}`);
  return appointments;
};

/**
 * Formatea un turno (reservado o disponible) para el calendario.
 * 
 *  DETECCIÓN CORRECTA:
 * - DISPONIBLE: status === 'AVAILABLE' o status === null/undefined
 * - RESERVADO: cualquier otro status (CONFIRMED, PENDING, etc.)
 * 
 * @param {Object} appointment - AppointmentSummaryDTO del backend
 * @param {string} companyId - ID de la empresa
 * @param {string} companyName - Nombre de la empresa
 * @param {string} companyColor - Color de la empresa
 * @returns {Object} Slot formateado
 */
const formatTimeSlot = (appointment, companyId, companyName, companyColor) => {
  //  FIX: Determinar correctamente si es disponible basándose en el status
  const isAvailable = !appointment.status || appointment.status === 'AVAILABLE';
  
  // Extraer date y times (soportar ambos formatos)
  let dateStr, startTimeStr, endTimeStr;
  
  if (appointment.startAt && appointment.endAt) {
    // Formato con LocalDateTime
    dateStr = extractDate(appointment.startAt);
    startTimeStr = extractTime(appointment.startAt);
    endTimeStr = extractTime(appointment.endAt);
  } else if (appointment.date && appointment.startTime && appointment.endTime) {
    //  Formato alternativo: date + startTime + endTime separados
    dateStr = appointment.date;
    startTimeStr = appointment.startTime.substring(0, 5); // "HH:mm:ss" -> "HH:mm"
    endTimeStr = appointment.endTime.substring(0, 5);
  } else {
    // Formato incompleto (no debería pasar si el backend está bien)
    logger.warn('[scheduleGenerators] Appointment sin date/times válidos:', appointment);
    return null;
  }
  
  //  Construir información de ubicación (sala y sucursal)
  const locationInfo = [];
  if (appointment.roomName) locationInfo.push(appointment.roomName);
  if (appointment.branchName) locationInfo.push(appointment.branchName);
  const locationText = locationInfo.length > 0 ? ` (${locationInfo.join(' - ')})` : '';
  
  const slot = {
    id: appointment.id || `available-${companyId}-${dateStr}-${startTimeStr}`,
    originalId: appointment.id,
    date: dateStr,
    startAt: appointment.startAt,
    endAt: appointment.endAt,
    start: startTimeStr,
    end: endTimeStr,
    title: isAvailable 
      ? `${companyName} - Disponible${locationText}` 
      : `${companyName} - ${appointment.clientName || 'Reservado'}${locationText}`,
    client: isAvailable ? 'Disponible' : (appointment.clientName || 'Cliente'),
    clientName: isAvailable ? 'Disponible' : (appointment.clientName || 'Cliente'),
    service: appointment.serviceName || (appointment.roomName ? `Sala: ${appointment.roomName}` : 'Consulta'),
    status: appointment.status || 'available-slot',
    color: companyColor,
    opacity: isAvailable ? AVAILABLE_SLOT_OPACITY : BOOKED_SLOT_OPACITY,
    isAvailable: isAvailable,
    isBooked: !isAvailable,
    companyId,
    companyName,
    roomId: appointment.roomId,
    roomName: appointment.roomName,
    branchId: appointment.branchId,
    branchName: appointment.branchName,
    professionalId: appointment.professionalId,
    professionalName: appointment.professionalName,
  };
  
  return slot;
};

// ==================== FUNCIONES LEGACY (ya no se usan) ====================
// Mantenidas por compatibilidad, pero el backend ahora genera todo

/**
 * Genera slots disponibles desde professional schedules.
 */
const generateProfessionalScheduleSlots = (
  schedules,
  companyId,
  companyName,
  companyColor,
  startDate,
  endDate
) => {
  const slots = [];
  const dateRange = getDateRange(startDate, endDate);
  
  dateRange.forEach((date) => {
    const weekdayName = getWeekdayName(date);
    const dateStr = formatDateToISO(date);
    
    schedules.forEach((schedule) => {
      // Validar que el schedule tenga los datos mínimos
      if (!schedule.weekday || !schedule.startTime || !schedule.endTime) {
        logger.warn('[scheduleGenerators] Skipping incomplete professional schedule:', schedule);
        return;
      }
      
      if (schedule.weekday === weekdayName) {
        const slotId = `company-${companyId}-prof-${schedule.id}-${dateStr}`;
        
        slots.push({
          id: slotId,
          date: dateStr,
          startAt: combineDateAndTime(dateStr, schedule.startTime),
          endAt: combineDateAndTime(dateStr, schedule.endTime),
          start: schedule.startTime,
          end: schedule.endTime,
          title: `${companyName} - Personal`,
          client: 'Disponible', //  FIX: usar 'client' en lugar de 'clientName'
          clientName: 'Disponible', // Mantener por compatibilidad
          service: schedule.room ? `Sala: ${schedule.room.name}` : 'Horario Personal',
          status: 'available-slot',
          color: companyColor,
          opacity: AVAILABLE_SLOT_OPACITY,
          isAvailable: true,
          companyId,
          companyName,
        });
      }
    });
  });
  
  logger.debug(`[scheduleGenerators] Generated ${slots.length} professional schedule slots for company ${companyId}`);
  return slots;
};

/**
 * Genera slots disponibles desde room schedule assignments.
 */
const generateRoomScheduleSlots = (
  assignments,
  companyId,
  companyName,
  companyColor,
  startDate,
  endDate
) => {
  const slots = [];
  const dateRange = getDateRange(startDate, endDate);
  
  dateRange.forEach((date) => {
    const weekdayName = getWeekdayName(date);
    const dateStr = formatDateToISO(date);
    
    assignments.forEach((assignment) => {
      // Validar datos mínimos
      if (!assignment.daysOfWeek || !assignment.startTime || !assignment.endTime) {
        logger.warn('[scheduleGenerators] Skipping incomplete room assignment:', assignment);
        return;
      }
      
      // Normalizar daysOfWeek a array de strings uppercase
      const daysOfWeekNames = Array.isArray(assignment.daysOfWeek)
        ? assignment.daysOfWeek.map((d) => d.toString().toUpperCase())
        : [];
      
      if (daysOfWeekNames.includes(weekdayName)) {
        const slotId = `company-${companyId}-room-${assignment.templateId}-${dateStr}`;
        
        const professionalsNames = assignment.assignedProfessionals
          ?.map((p) => p.fullName)
          .join(', ') || '';
        
        slots.push({
          id: slotId,
          date: dateStr,
          startAt: combineDateAndTime(dateStr, assignment.startTime),
          endAt: combineDateAndTime(dateStr, assignment.endTime),
          start: assignment.startTime,
          end: assignment.endTime,
          title: `${companyName} - ${assignment.room?.name || 'Sala'}`,
          client: 'Disponible', //  FIX: usar 'client' en lugar de 'clientName'
          clientName: 'Disponible', // Mantener por compatibilidad
          service: professionalsNames ? `Con: ${professionalsNames}` : 'Sala',
          status: 'available-slot',
          color: companyColor,
          opacity: AVAILABLE_SLOT_OPACITY,
          isAvailable: true,
          companyId,
          companyName,
          roomId: assignment.room?.id,
          professionals: assignment.assignedProfessionals?.map(p => p.fullName) || [], //  Agregar para el calendario
        });
      }
    });
  });
  
  logger.debug(`[scheduleGenerators] Generated ${slots.length} room schedule slots for company ${companyId}`);
  return slots;
};

/**
 * Parsea appointments confirmados desde el backend.
 */
const parseConfirmedAppointments = (
  appointments,
  companyId,
  companyName,
  companyColor
) => {
  const parsed = [];
  
  appointments.forEach((apt) => {
    // Validar appointment
    const validation = validateAppointment(apt);
    if (!validation.isValid) {
      logger.warn('[scheduleGenerators] Skipping invalid appointment:', apt, validation.errors);
      return;
    }
    
    try {
      //  FIX: ID único incluyendo companyId para prevenir colisiones
      const slotId = `company-${companyId}-apt-${apt.id}`;
      
      //  ARQUITECTURA SIMPLIFICADA: Soportar ambos formatos
      // Nuevo formato: date + startTime + endTime
      // Legacy formato: startAt + endAt
      let dateStr, startTimeStr, endTimeStr, startAtFull, endAtFull;
      
      if (apt.date && apt.startTime && apt.endTime) {
        // Nuevo formato (arquitectura simplificada)
        dateStr = apt.date;
        startTimeStr = apt.startTime;
        endTimeStr = apt.endTime;
        startAtFull = combineDateAndTime(apt.date, apt.startTime);
        endAtFull = combineDateAndTime(apt.date, apt.endTime);
      } else if (apt.startAt && apt.endAt) {
        // Legacy formato
        dateStr = extractDate(apt.startAt);
        startTimeStr = extractTime(apt.startAt);
        endTimeStr = extractTime(apt.endAt);
        startAtFull = apt.startAt;
        endAtFull = apt.endAt;
      } else {
        logger.warn('[scheduleGenerators] Appointment missing date/time fields:', apt);
        return;
      }
      
      parsed.push({
        id: slotId,
        originalId: apt.id, // Mantener ID original para deduplicación
        date: dateStr,
        startAt: startAtFull,
        endAt: endAtFull,
        start: startTimeStr,
        end: endTimeStr,
        title: `${companyName} - ${apt.clientName || 'Cliente'}`,
        client: apt.clientName || 'Cliente', //  FIX: usar 'client' que espera el calendario
        clientName: apt.clientName || 'Cliente', // Mantener por compatibilidad
        service: apt.serviceName || 'Servicio',
        status: apt.status || 'Confirmado',
        color: companyColor,
        opacity: BOOKED_SLOT_OPACITY,
        isBooked: true,
        companyId,
        companyName,
      });
    } catch (error) {
      logger.error('[scheduleGenerators] Error parsing appointment:', apt, error);
    }
  });
  
  logger.debug(`[scheduleGenerators] Parsed ${parsed.length} confirmed appointments for company ${companyId}`);
  return parsed;
};

