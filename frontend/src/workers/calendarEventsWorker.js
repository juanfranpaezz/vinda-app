/**
 * Web Worker para procesar eventos de calendario.
 * 
 *  FIX: Mueve cálculos pesados fuera del hilo principal para mejorar performance.
 * 
 * @module calendarEventsWorker
 */

/**
 * Convierte appointments a eventos de FullCalendar.
 * 
 * @param {Array} appointments - Array de appointments
 * @returns {Array} Array de eventos de FullCalendar
 */
function processAppointmentEvents(appointments) {
  if (!Array.isArray(appointments)) return [];

  return appointments
    .filter((apt) => apt.status !== 'CANCELLED')
    .map((apt) => {
      const isAsClient = apt.type === 'client' || apt.appointmentType === 'client';
      return {
        id: `appointment-${apt.id}`,
        title: isAsClient 
          ? ` ${apt.professionalName || 'Profesional'}` 
          : apt.ClientName || 'Sin cliente',
        start: apt.startAt,
        end: apt.endAt,
        backgroundColor: isAsClient ? '#4a4a4a' : '#000000',
        borderColor: isAsClient ? '#4a4a4a' : '#000000',
        textColor: '#ffffff',
        display: 'block',
        extendedProps: {
          status: apt.status,
          ClientName: apt.ClientName,
          professionalName: apt.professionalName,
          ClientId: apt.ClientId,
          professionalId: apt.professionalId,
          modality: apt.modality,
          appointment: apt,
          type: 'appointment',
          appointmentType: apt.type || apt.appointmentType,
        },
      };
    });
}

/**
 * Genera eventos de slots disponibles basados en business hours.
 * 
 * @param {Object} params - Parámetros
 * @param {Array} params.businessHours - Business hours config
 * @param {Array} params.appointments - Appointments existentes
 * @param {Object} params.profile - Perfil del profesional
 * @param {Date|string} params.currentDate - Fecha actual
 * @returns {Array} Array de eventos de slots disponibles
 */
function processAvailableSlotsEvents({ businessHours, appointments, profile, currentDate }) {
  if (!businessHours || !Array.isArray(businessHours) || !profile) return [];

  const events = [];
  const startDate = new Date(currentDate);
  startDate.setDate(startDate.getDate() - 7); // 7 días antes
  const endDate = new Date(currentDate);
  endDate.setDate(endDate.getDate() + 14); // 14 días después

  const slotMinutes = profile.defaultSlotMinutes || 45;

  // Para cada día en el rango visible
  for (let date = new Date(startDate); date <= endDate; date.setDate(date.getDate() + 1)) {
    const dayOfWeek = date.getDay() === 0 ? 7 : date.getDay();
    const dayBusinessHours = businessHours.filter((bh) => bh.daysOfWeek.includes(dayOfWeek));

    if (dayBusinessHours.length === 0) continue;

    const dateStr = date.toISOString().split('T')[0];
    const dayAppointments = Array.isArray(appointments)
      ? appointments.filter((apt) => {
          const aptDate = new Date(apt.startAt).toISOString().split('T')[0];
          return aptDate === dateStr && apt.status !== 'CANCELLED';
        })
      : [];

    dayBusinessHours.forEach((bh) => {
      let currentTime = new Date(`${dateStr}T${bh.startTime}`);
      const endDateTime = new Date(`${dateStr}T${bh.endTime}`);

      while (currentTime < endDateTime) {
        const slotEnd = new Date(currentTime.getTime() + slotMinutes * 60000);
        if (slotEnd > endDateTime) break;

        // Verificar si está ocupado
        const isOccupied = dayAppointments.some((apt) => {
          const aptStart = new Date(apt.startAt);
          const aptEnd = new Date(apt.endAt);
          return (currentTime < aptEnd && slotEnd > aptStart);
        });

        if (!isOccupied) {
          events.push({
            id: `available-${dateStr}-${currentTime.toTimeString().slice(0, 5)}`,
            title: '',
            start: currentTime.toISOString(),
            end: slotEnd.toISOString(),
            backgroundColor: '#e5e5e5',
            borderColor: '#d4d4d4',
            display: 'background',
            classNames: ['available-slot'],
            extendedProps: {
              type: 'available',
            },
          });
        }

        currentTime = slotEnd;
      }
    });
  }

  return events;
}

/**
 * Procesa eventos de schedule blocks (para ProfessionalScheduleModal).
 * 
 * @param {Object} params - Parámetros
 * @param {Array} params.availableSchedule - Schedule blocks disponibles
 * @param {Array} params.appointments - Appointments existentes
 * @param {number} params.slotDuration - Duración de slot en minutos
 * @param {Function} params.timeToMinutes - Función helper (no se puede pasar, se implementa aquí)
 * @param {Function} params.minutesToTime - Función helper (no se puede pasar, se implementa aquí)
 * @param {Function} params.getNextDatesForWeekday - Función helper (no se puede pasar, se implementa aquí)
 * @returns {Array} Array de eventos de FullCalendar
 */
function processScheduleBlockEvents({ availableSchedule, appointments, slotDuration }) {
  if (!Array.isArray(availableSchedule) || availableSchedule.length === 0) return [];

  // Helper functions (duplicadas porque no se pueden pasar funciones al worker)
  const timeToMinutes = (timeStr) => {
    const [hours, minutes] = timeStr.split(':').map(Number);
    return hours * 60 + minutes;
  };

  const minutesToTime = (mins) => {
    const hours = Math.floor(mins / 60);
    const minutes = mins % 60;
    return `${String(hours).padStart(2, '0')}:${String(minutes).padStart(2, '0')}`;
  };

  const getNextDatesForWeekday = (weekday, daysAhead = 30) => {
    const dates = [];
    const today = new Date();
    
    for (let i = 0; i <= daysAhead; i++) {
      const date = new Date(today);
      date.setDate(today.getDate() + i);
      const dayOfWeek = date.getDay() === 0 ? 7 : date.getDay();
      
      if (dayOfWeek === weekday) {
        dates.push(date.toISOString().split('T')[0]);
      }
    }
    
    return dates;
  };

  const events = [];
  
  // Crear un mapa de turnos ocupados para búsqueda rápida
  const occupiedSlots = new Map();
  if (Array.isArray(appointments) && appointments.length > 0) {
    appointments.forEach(apt => {
      const startDateTime = new Date(apt.startAt).toISOString();
      occupiedSlots.set(startDateTime, apt);
    });
  }
  
  // Generar slots para cada schedule block
  availableSchedule.forEach(block => {
    const startMins = timeToMinutes(block.startTime);
    const endMins = timeToMinutes(block.endTime);
    const weekday = block.weekday;
    
    // Obtener fechas para este día de la semana
    const dates = getNextDatesForWeekday(weekday, 30);
    
    // Generar slots para cada fecha
    dates.forEach(date => {
      let currentMins = startMins;
      
      while (currentMins + slotDuration <= endMins) {
        const slotStartTime = minutesToTime(currentMins);
        const slotEndTime = minutesToTime(currentMins + slotDuration);
        
        const startDateTime = `${date}T${slotStartTime}:00`;
        const endDateTime = `${date}T${slotEndTime}:00`;
        
        // Verificar si este slot está ocupado
        const appointment = occupiedSlots.get(startDateTime);
        const isOccupied = !!appointment;
        
        // Paleta de colores profesional: Azul para turnos
        const color = isOccupied ? '#0f3a5a' : '#eef4f8';
        const borderColor = isOccupied ? '#0f3a5a' : '#a8c9e0';
        const textColor = isOccupied ? '#ffffff' : '#0f3a5a';
        
        events.push({
          id: `slot-${date}-${slotStartTime}`,
          title: isOccupied ? (appointment.clientName || 'Ocupado') : '',
          start: startDateTime,
          end: endDateTime,
          backgroundColor: color,
          borderColor: borderColor,
          textColor: textColor,
          display: 'block',
          extendedProps: {
            isOccupied,
            type: 'slot',
            appointment: appointment || null,
          },
        });
        
        currentMins += slotDuration;
      }
    });
  });
  
  return events;
}

/**
 * Handler principal del Web Worker.
 */
self.onmessage = function(e) {
  const { type, payload } = e.data;

  try {
    let result = [];

    switch (type) {
      case 'PROCESS_APPOINTMENT_EVENTS':
        result = processAppointmentEvents(payload.appointments);
        break;

      case 'PROCESS_AVAILABLE_SLOTS_EVENTS':
        result = processAvailableSlotsEvents(payload);
        break;

      case 'PROCESS_SCHEDULE_BLOCK_EVENTS':
        result = processScheduleBlockEvents(payload);
        break;

      case 'COMBINE_EVENTS':
        // Combinar múltiples arrays de eventos
        result = (payload.eventArrays || []).flat();
        break;

      default:
        throw new Error(`Unknown message type: ${type}`);
    }

    self.postMessage({
      success: true,
      type,
      result,
    });
  } catch (error) {
    self.postMessage({
      success: false,
      type,
      error: {
        message: error.message,
        stack: error.stack,
      },
    });
  }
};

