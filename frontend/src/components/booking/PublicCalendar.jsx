import React, { useState, useEffect } from 'react';
import { publicAvailabilityAPI } from '../../services/api/publicAvailabilityAPI';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './PublicCalendar.css';

/**
 * Calendario público para mostrar y seleccionar slots disponibles.
 * Vista: Calendario semanal tipo grid (similar a AdvancedCalendar).
 * 
 * @param {Object} props
 * @param {number} props.professionalId - ID del profesional
 * @param {number} [props.branchId] - ID de la sucursal (opcional)
 * @param {Function} props.onSlotSelect - Callback cuando se selecciona un slot
 * @param {Object} props.selectedSlot - Slot actualmente seleccionado
 */
const PublicCalendar = ({ professionalId, branchId, onSlotSelect, selectedSlot }) => {
  const [slots, setSlots] = useState([]);
  const [loading, setLoading] = useState(false);
  const [currentWeekStart, setCurrentWeekStart] = useState(getStartOfWeek(new Date()));

  useEffect(() => {
    if (professionalId) {
      loadAvailability();
    }
  }, [professionalId, branchId, currentWeekStart]);

  /**
   * Obtiene el inicio de la semana (lunes) de una fecha.
   */
  function getStartOfWeek(date) {
    const d = new Date(date);
    const day = d.getDay();
    const diff = d.getDate() - day + (day === 0 ? -6 : 1); // Ajustar para que lunes sea el inicio
    return new Date(d.setDate(diff));
  }

  /**
   * Formatea una fecha a YYYY-MM-DD.
   */
  function formatDate(date) {
    return date.toISOString().split('T')[0];
  }

  /**
   * Carga slots disponibles para la semana actual.
   */
  const loadAvailability = async () => {
    setLoading(true);
    try {
      const weekEnd = new Date(currentWeekStart);
      weekEnd.setDate(weekEnd.getDate() + 6); // 7 días desde el inicio

      const data = await publicAvailabilityAPI.getProfessionalAvailability(
        professionalId,
        formatDate(currentWeekStart),
        formatDate(weekEnd),
        branchId
      );

      setSlots(data || []);
    } catch (error) {
      logger.error('Error loading availability', error);
      showToast('Error al cargar disponibilidad', 'error');
      setSlots([]);
    } finally {
      setLoading(false);
    }
  };

  /**
   * Navega a la semana anterior.
   */
  const previousWeek = () => {
    const newStart = new Date(currentWeekStart);
    newStart.setDate(newStart.getDate() - 7);
    // No permitir semanas pasadas
    if (newStart >= getStartOfWeek(new Date())) {
      setCurrentWeekStart(newStart);
    }
  };

  /**
   * Navega a la semana siguiente.
   */
  const nextWeek = () => {
    const newStart = new Date(currentWeekStart);
    newStart.setDate(newStart.getDate() + 7);
    setCurrentWeekStart(newStart);
  };

  /**
   * Agrupa slots por fecha y hora.
   */
  const groupSlotsByDateAndTime = () => {
    const grouped = {};
    slots.forEach((slot) => {
      const date = slot.startAt.split('T')[0]; // YYYY-MM-DD
      const time = formatTime(slot.startAt);
      
      if (!grouped[date]) {
        grouped[date] = {};
      }
      if (!grouped[date][time]) {
        grouped[date][time] = [];
      }
      grouped[date][time].push(slot);
    });
    return grouped;
  };

  /**
   * Obtiene todas las horas únicas de los slots (para las filas del grid).
   */
  const getUniqueTimeSlots = () => {
    const times = new Set();
    slots.forEach((slot) => {
      times.add(formatTime(slot.startAt));
    });
    return Array.from(times).sort();
  };

  /**
   * Obtiene los 7 días de la semana actual.
   */
  const getWeekDays = () => {
    const days = [];
    for (let i = 0; i < 7; i++) {
      const day = new Date(currentWeekStart);
      day.setDate(day.getDate() + i);
      days.push(day);
    }
    return days;
  };

  /**
   * Formatea una fecha para mostrar (ej: "Lun 20 Ene").
   */
  const formatDisplayDate = (dateString) => {
    const date = new Date(dateString + 'T00:00:00');
    const days = ['Dom', 'Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb'];
    const months = ['Ene', 'Feb', 'Mar', 'Abr', 'May', 'Jun', 'Jul', 'Ago', 'Sep', 'Oct', 'Nov', 'Dic'];
    return `${days[date.getDay()]} ${date.getDate()} ${months[date.getMonth()]}`;
  };

  /**
   * Formatea el nombre del día para el header del grid.
   */
  const formatDayName = (date) => {
    const days = ['Dom', 'Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb'];
    return days[date.getDay()];
  };

  /**
   * Formatea una hora para mostrar (ej: "14:30").
   */
  const formatTime = (datetime) => {
    const date = new Date(datetime);
    return date.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
  };

  /**
   * Verifica si un slot está seleccionado.
   */
  const isSelected = (slot) => {
    return selectedSlot && selectedSlot.appointmentId === slot.appointmentId;
  };

  const groupedSlots = groupSlotsByDateAndTime();
  const timeSlots = getUniqueTimeSlots();
  const weekDays = getWeekDays();
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  return (
    <div className="public-calendar">
      {/* Header de navegación */}
      <div className="calendar-header">
        <button
          className="nav-btn"
          onClick={previousWeek}
          disabled={currentWeekStart <= getStartOfWeek(new Date())}
        >
          ←
        </button>
        <h3 className="week-title">
          {formatDisplayDate(formatDate(currentWeekStart))} - {formatDisplayDate(formatDate(new Date(currentWeekStart.getTime() + 6 * 24 * 60 * 60 * 1000)))}
        </h3>
        <button className="nav-btn" onClick={nextWeek}>
          →
        </button>
      </div>

      {/* Contenido */}
      {loading ? (
        <div className="calendar-loading">
          <LoadingSpinnerBlock minHeight="180px" />
        </div>
      ) : slots.length === 0 ? (
        <div className="calendar-empty">
          <p> No hay horarios disponibles esta semana</p>
          <p className="empty-hint">Intenta con otra semana</p>
        </div>
      ) : (
        <div className="calendar-grid-container">
          {/* Grid de calendario */}
          <div className="calendar-grid">
            {/* Header con días de la semana */}
            <div className="grid-header">
              <div className="time-header">Hora</div>
              {weekDays.map((day) => {
                const isToday = day.toDateString() === today.toDateString();
                return (
                  <div key={day.toISOString()} className={`day-header ${isToday ? 'today' : ''}`}>
                    <div className="day-name">{formatDayName(day)}</div>
                    <div className="day-date">{day.getDate()}</div>
                  </div>
                );
              })}
            </div>

            {/* Filas de horarios */}
            <div className="grid-body">
              {timeSlots.map((time) => (
                <div key={time} className="time-row">
                  <div className="time-cell">{time}</div>
                  {weekDays.map((day) => {
                    const dateKey = formatDate(day);
                    const slotsAtTime = groupedSlots[dateKey]?.[time] || [];
                    const slot = slotsAtTime[0]; // Solo mostramos el primero si hay múltiples
                    // Check if slot is in the past (including time for today)
                    const now = new Date();
                    const slotDateTime = new Date(`${dateKey}T${time}:00`);
                    const isPast = slotDateTime <= now;

                    return (
                      <div key={`${dateKey}-${time}`} className="slot-cell">
                        {slot && !isPast ? (
                          <button
                            className={`slot-btn ${isSelected(slot) ? 'selected' : ''}`}
                            onClick={() => onSlotSelect(slot)}
                            title={`${time} - ${slot.durationMinutes} min`}
                          >
                            <span className="slot-duration">{slot.durationMinutes}min</span>
                            {slot.modality === 'IN_PERSON' && <span className="slot-icon"></span>}
                            {slot.modality === 'VIRTUAL' && <span className="slot-icon"></span>}
                          </button>
                        ) : (
                          !isPast && <div className="slot-empty"></div>
                        )}
                      </div>
                    );
                  })}
                </div>
              ))}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default PublicCalendar;

