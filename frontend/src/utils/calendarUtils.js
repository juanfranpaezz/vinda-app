/**
 * Calendar utility functions
 */

import { format, isSameDay } from 'date-fns';
import { createLocalDate } from './weekdayUtils';
import logger from './logger';

export const timeToMinutes = (time) => {
  if (!time || typeof time !== 'string') {
    return 0;
  }
  const parts = time.split(':');
  if (parts.length < 2) return 0;
  const [h, m] = parts.map(Number);
  return (h || 0) * 60 + (m || 0);
};

export const formatMinutesToTime = (minutes) => {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
};

/**
 * Generate calendar slots for a specific date
 * @param {Date} date - La fecha específica para la que generar slots
 * @param {number} slotDuration - Duración de cada slot en minutos
 * @param {Object} schedule - Horarios por día de la semana (1-7)
 * @param {Array} allAppointments - Todos los appointments con campo 'date' en formato ISO
 */
export const generateCalendarSlots = (date, slotDuration, schedule, allAppointments) => {
  
  // Obtener weekday de la fecha (0=Dom, 1=Lun, ..., 6=Sáb) -> convertir a ISO (1=Lun, 7=Dom)
  const jsWeekday = date.getDay();
  const weekday = jsWeekday === 0 ? 7 : jsWeekday;
  
  const daySchedule = schedule[weekday];
  
  //  Si no hay schedule, verificar si hay appointments existentes que mostrar
  if (!daySchedule) {
    // Filtrar appointments para este día (temporalmente sin filtrar por isExisting para debug)
    const existingBookings = allAppointments.filter(booking => {
      if (!booking.date) {
        return false;
      }
      const bookingDate = createLocalDate(booking.date);
      const isSame = isSameDay(bookingDate, date);
      if (!isSame) {
        return false;
      }
      return true; //  TEMPORAL: Mostrar todos los appointments de este día, sin filtrar por isExisting
    });
    
    if (existingBookings.length === 0) {
      return { available: [], booked: [] };
    }

    // Hay appointments existentes, procesarlos sin schedule
    const bookedSlots = existingBookings.map(booking => {
      let startTime = booking.start || booking.startTime || '';
      let endTime = booking.end || booking.endTime || '';
      
      if (startTime.includes('T')) {
        startTime = startTime.split('T')[1];
      }
      if (endTime.includes('T')) {
        endTime = endTime.split('T')[1];
      }
      
      //  FIX: Extraer fecha del ID si no está disponible como propiedad
      let bookingDate = booking.date;
      if (!bookingDate && booking.id && typeof booking.id === 'string') {
        const idParts = booking.id.split('-');
        if (idParts.length >= 4 && idParts[0] === 'available') {
          bookingDate = `${idParts[1]}-${idParts[2]}-${idParts[3]}`;
        } else {
          bookingDate = date.toISOString().split('T')[0];
        }
      }
      
      return {
        startMinutes: timeToMinutes(startTime),
        endMinutes: timeToMinutes(endTime),
        startTime: startTime,
        endTime: endTime,
        client: booking.client || booking.clientName,
        email: booking.email || '',
        service: booking.service || 'Consulta',
        status: booking.status || 'AVAILABLE',
        companyName: booking.companyName || '',
        branchName: booking.branchName || '',
        branchAddress: booking.branchAddress || '',
        roomNumber: booking.roomNumber || '',
        roomName: booking.roomName || '',
        professionals: booking.professionals || [],
        professionalName: booking.professionalName || '',
        assignedProfessionalNames: booking.assignedProfessionalNames || [],
        maxCapacity: booking.maxCapacity || 1,
        currentParticipants: booking.currentParticipants || 0,
        color: booking.color || null,
        customColor: booking.customColor || null,
        isPreview: booking.isPreview || false,
        isExisting: booking.isExisting || false,
        hasConflict: booking.hasConflict || false,
        conflictZones: booking.conflictZones || [],
        title: booking.title || null,
        id: booking.id || null,
        date: bookingDate,
        start: startTime,
        end: endTime,
        time: startTime,
        appointmentId: booking.appointmentId || booking.id || null,
        _slotData: booking._slotData || null,
        _originalSlot: booking._originalSlot || null,
        // ── Campos de familia ──────────────────────────────────────────
        isPrivateSlot: booking.isPrivateSlot || false,
        familyTag: booking.familyTag || null,
        isGhostAppointment: booking.isGhostAppointment || false,
        bookedForFamilyMemberId: booking.bookedForFamilyMemberId || null,
        bookedForFamilyMemberName: booking.bookedForFamilyMemberName || null,
        bookedByUserId: booking.bookedByUserId || null,
        bookedByUserName: booking.bookedByUserName || null,
        isPersonalEvent: booking.isPersonalEvent || false,
        personalPriority: booking.personalPriority || null,
        personalEventSeriesId: booking.personalEventSeriesId || null,
        fixedClassEnrollmentId: booking.fixedClassEnrollmentId ?? null,
        creditTransactionId: booking.creditTransactionId ?? null,
      };
    });
    
    return { available: [], booked: bookedSlots };
  }

  const startMinutes = timeToMinutes(daySchedule.start);
  const endMinutes = timeToMinutes(daySchedule.end);

  // Filter booked appointments for this SPECIFIC date
  const dayBookings = allAppointments.filter(booking => {
    if (!booking.date) {
      logger.warn('[calendarUtils] Booking missing date:', booking);
      return false;
    }
    
    // Comparar fechas (ignorar hora)
    // IMPORTANTE: Parsear booking.date como fecha local para evitar desfase UTC
    const bookingDate = createLocalDate(booking.date);
    const isSameDate = isSameDay(bookingDate, date);
    
    if (!isSameDate) {
      return false;
    }
    
    //  ARQUITECTURA SIMPLIFICADA: Soportar múltiples formatos de tiempo
    // Prioridad: start/end > startTime/endTime > extract from startAt/endAt
    let startTime = booking.start || booking.startTime;
    let endTime = booking.end || booking.endTime;
    
    //  FIX: Si start/end tienen formato ISO completo (YYYY-MM-DDTHH:mm:ss), extraer solo la hora
    if (startTime && startTime.includes('T')) {
      startTime = startTime.split('T')[1]; // "2024-01-15T08:00:00" -> "08:00:00"
    }
    if (endTime && endTime.includes('T')) {
      endTime = endTime.split('T')[1]; // "2024-01-15T09:00:00" -> "09:00:00"
    }
    
    if (!startTime || !endTime) {
      logger.warn('[calendarUtils] Booking missing time fields', {
        id: booking.id,
        date: booking.date,
        start: booking.start,
        startTime: booking.startTime,
        end: booking.end,
        endTime: booking.endTime,
        extracted_startTime: startTime,
        extracted_endTime: endTime,
        keys: Object.keys(booking)
      });
      return false;
    }
    
    const bookingStart = timeToMinutes(startTime);
    const bookingEnd = timeToMinutes(endTime);
    
    //  Siempre mostrar appointments existentes o preview, sin validar schedule
    if (booking.isExisting || booking.isPreview) {
      return true;
    }
    
    // Validate booking is within schedule (solo para appointments normales)
    return bookingStart >= startMinutes && bookingEnd <= endMinutes;
  });
  
  
  const bookedSlots = dayBookings.map(booking => {
    //  ARQUITECTURA SIMPLIFICADA: Soportar múltiples formatos
    let startTime = booking.start || booking.startTime || '';
    let endTime = booking.end || booking.endTime || '';
    
    //  FIX: Si tienen formato ISO completo, extraer solo la hora
    if (startTime.includes('T')) {
      startTime = startTime.split('T')[1];
    }
    if (endTime.includes('T')) {
      endTime = endTime.split('T')[1];
    }
    
    //  FIX: Extraer fecha del ID si no está disponible como propiedad
    let bookingDate = booking.date;
    if (!bookingDate && booking.id && typeof booking.id === 'string') {
      // Intentar parsear fecha del ID formato: "available-2026-02-13-15:00-104"
      const idParts = booking.id.split('-');
      if (idParts.length >= 4 && idParts[0] === 'available') {
        bookingDate = `${idParts[1]}-${idParts[2]}-${idParts[3]}`; // "2026-02-13"
      } else if (idParts.length >= 3) {
        // Formato alternativo: "agenda-123" o similar, intentar extraer de otros campos
        bookingDate = date.toISOString().split('T')[0]; // Usar fecha del día actual del calendario
      }
    }
    
    return {
      startMinutes: timeToMinutes(startTime),
      endMinutes: timeToMinutes(endTime),
      startTime: startTime,
      endTime: endTime,
      client: booking.client || booking.clientName,
      email: booking.email || '',
      service: booking.service || 'Consulta',
      status: booking.status || 'AVAILABLE',  //  FIX: Default debe ser AVAILABLE, no Confirmado
      // Nuevos campos de empresa/sucursal/sala/profesionales
      companyName: booking.companyName || '',
      branchName: booking.branchName || '',
      branchAddress: booking.branchAddress || '',
      roomNumber: booking.roomNumber || '',
      roomName: booking.roomName || '', //  AGREGADO
      professionals: booking.professionals || [],
      professionalName: booking.professionalName || '', //  AGREGADO
      assignedProfessionalNames: booking.assignedProfessionalNames || [], //  AGREGADO
      // Capacidad para turnos grupales
      maxCapacity: booking.maxCapacity || 1,
      currentParticipants: booking.currentParticipants || 0,
      color: booking.color || null,
      customColor: booking.customColor || null,
      isPreview: booking.isPreview || false,
      isExisting: booking.isExisting || false,
      hasConflict: booking.hasConflict || false,
      conflictZones: booking.conflictZones || [],
      title: booking.title || null,
      id: booking.id,
      date: bookingDate,
      start: startTime,
      end: endTime,
      time: startTime,
      appointmentId: booking.appointmentId || booking.id,
      recurrence: booking.recurrence,
      className: booking.className || '',
      _slotData: booking._slotData || null,
      // ── Campos de familia ──────────────────────────────────────────
      isPrivateSlot: booking.isPrivateSlot || false,
      familyTag: booking.familyTag || null,
      isGhostAppointment: booking.isGhostAppointment || false,
      bookedForFamilyMemberId: booking.bookedForFamilyMemberId || null,
      bookedForFamilyMemberName: booking.bookedForFamilyMemberName || null,
      bookedByUserId: booking.bookedByUserId || null,
      bookedByUserName: booking.bookedByUserName || null,
      isPersonalEvent: booking.isPersonalEvent || false,
      personalPriority: booking.personalPriority || null,
      personalEventSeriesId: booking.personalEventSeriesId || null,
      fixedClassEnrollmentId: booking.fixedClassEnrollmentId ?? null,
      creditTransactionId: booking.creditTransactionId ?? null,
    };
  });

  // Generate available slots avoiding booked ones
  const availableSlots = [];
  let currentTime = startMinutes;
  
  while (currentTime < endMinutes) {
    const slotEnd = currentTime + slotDuration;
    
    if (slotEnd > endMinutes) break;
    
    // Check overlap with bookings
    const overlaps = bookedSlots.some(booking => 
      currentTime < booking.endMinutes && slotEnd > booking.startMinutes
    );
    
    if (!overlaps) {
      availableSlots.push({
        startMinutes: currentTime,
        endMinutes: slotEnd,
        startTime: formatMinutesToTime(currentTime),
        endTime: formatMinutesToTime(slotEnd),
        date: date.toISOString().split('T')[0], //  FIX: Agregar fecha para que el handler pueda identificar el slot
      });
    }
    
    currentTime += slotDuration;
  }

  return {
    available: availableSlots,
    booked: bookedSlots,
  };
};

/**
 * Calculate the time range to display in the calendar based on schedule or appointments.
 * Adds 1 hour buffer before/after for better UX.
 * 
 * @param {Object} schedule - Schedule object {1: {start, end}, 2: {start, end}, ...}
 * @param {Array} appointments - Array of appointments with startTime/endTime or start/end
 * @returns {Object} {startHour, endHour} - Hour range to display (0-24)
 */
export const calculateScheduleTimeRange = (schedule, appointments = []) => {
  //  Validar inputs vacíos/nulos
  if (!schedule && (!appointments || appointments.length === 0)) {
    return { startHour: 0, endHour: 24 };
  }
  
  let minHour = 24;
  let maxHour = 0;
  
  // Extract from schedule if provided
  if (schedule && typeof schedule === 'object') {
    Object.values(schedule).forEach(day => {
      if (day && day.start && day.end) {
        const startHour = Math.floor(timeToMinutes(day.start) / 60);
        const endHour = Math.ceil(timeToMinutes(day.end) / 60);
        minHour = Math.min(minHour, startHour);
        maxHour = Math.max(maxHour, endHour);
      }
    });
  }
  
  // Extract from appointments if provided
  if (appointments && appointments.length > 0) {
    appointments.forEach(apt => {
      const startTime = apt.startTime || apt.start || '';
      const endTime = apt.endTime || apt.end || '';
      
      if (startTime) {
        const cleanStart = startTime.includes('T') ? startTime.split('T')[1] : startTime;
        const startHour = Math.floor(timeToMinutes(cleanStart) / 60);
        minHour = Math.min(minHour, startHour);
      }
      
      if (endTime) {
        const cleanEnd = endTime.includes('T') ? endTime.split('T')[1] : endTime;
        const endHour = Math.ceil(timeToMinutes(cleanEnd) / 60);
        maxHour = Math.max(maxHour, endHour);
      }
    });
  }
  
  // Fallback to full day if no valid data
  //  FIX CRÍTICO: Usar && en lugar de || para que si hay schedule válido pero sin appointments, 
  // no caiga al fallback 0-24
  if (minHour === 24 && maxHour === 0) {
    return { startHour: 0, endHour: 24 };
  }
  
  // Add 1 hour buffer before and after, clamp to 0-24
  const bufferedStart = Math.max(0, minHour - 1);
  const bufferedEnd = Math.min(24, maxHour + 1);
  
  return {
    startHour: bufferedStart,
    endHour: bufferedEnd
  };
};

/**
 * Get current time position in pixels (for "now" indicator)
 */
export const getCurrentTimePosition = () => {
  const now = new Date();
  const currentHour = now.getHours();
  const currentMinute = now.getMinutes();
  const totalMinutes = currentHour * 60 + currentMinute;
  
  if (currentHour > 23) return null;
  
  return totalMinutes * 1; // 1px per minute
};

