import React from 'react';
import ViewSwitcher from './ViewSwitcher';
import { CALENDAR_VIEWS, VIEW_DISPLAY_CONFIG } from '../../config/calendarViewConfig';
import { format } from 'date-fns';
import { es } from 'date-fns/locale';

const CalendarToolbar = ({ 
  currentDate, 
  currentView, 
  onViewChange, 
  navigation, 
  slotDuration, 
  onSlotDurationChange,
  onDateChange,
  weekStartsOn,
  onWeekStartsOnChange,
  isWeekTransposed,
  onWeekTransposedChange
}) => {
  // Format title según vista
  const formatDateRange = () => {
    switch (currentView) {
      case CALENDAR_VIEWS.DAY:
        return format(currentDate, "EEEE d 'de' MMMM 'de' yyyy", { locale: es });
      case CALENDAR_VIEWS.WEEK:
        return format(currentDate, "MMMM 'de' yyyy", { locale: es });
      case CALENDAR_VIEWS.MONTH:
        return format(currentDate, "MMMM 'de' yyyy", { locale: es });
      case CALENDAR_VIEWS.YEAR:
        return format(currentDate, 'yyyy', { locale: es });
      default:
        return format(currentDate, "MMMM 'de' yyyy", { locale: es });
    }
  };
  
  // Mostrar slot duration solo en vistas Día/Semana
  const showSlotDuration = VIEW_DISPLAY_CONFIG[currentView]?.showSlotDuration ?? true;
  
  // Mostrar toggle de inicio de semana solo en vista Semana
  const showWeekStartToggle = currentView === CALENDAR_VIEWS.WEEK;

  // Handler para date picker
  const handleDateChange = (e) => {
    const newDate = new Date(e.target.value);
    if (!isNaN(newDate.getTime())) {
      onDateChange(newDate);
    }
  };

  // Formatear fecha para input type="date" (YYYY-MM-DD)
  const formatDateForInput = () => {
    return format(currentDate, 'yyyy-MM-dd');
  };

  return (
    <div className="calendar-toolbar" role="toolbar" aria-label="Controles del calendario">
      <div className="toolbar-left">
        <button 
          className="toolbar-btn toolbar-btn-icon" 
          onClick={navigation.goToToday}
          aria-label="Ir al día de hoy"
        >
          <svg className="toolbar-btn-svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
            <rect x="3" y="4" width="18" height="18" rx="2" ry="2" />
            <line x1="16" y1="2" x2="16" y2="6" />
            <line x1="8" y1="2" x2="8" y2="6" />
            <line x1="3" y1="10" x2="21" y2="10" />
          </svg>
          Hoy
        </button>

        <div className="toolbar-nav" role="group" aria-label="Navegación de calendario">
          <button 
            className="toolbar-btn toolbar-btn-icon-only" 
            onClick={navigation.goToPrev}
            aria-label={`Período anterior`}
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
              <polyline points="15 18 9 12 15 6" />
            </svg>
          </button>

          {/* Date picker para seleccionar fecha exacta */}
          <input
            type="date"
            className="toolbar-date-picker"
            value={formatDateForInput()}
            onChange={handleDateChange}
            aria-label="Seleccionar fecha"
          />

          <button 
            className="toolbar-btn toolbar-btn-icon-only" 
            onClick={navigation.goToNext}
            aria-label={`Período siguiente`}
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
              <polyline points="9 18 15 12 9 6" />
            </svg>
          </button>
        </div>

        <h1 className="toolbar-title" aria-live="polite">{formatDateRange()}</h1>
      </div>

      <div className="toolbar-right">
        {/* Toggle inicio de semana: Solo visible en vista Semana */}
        {showWeekStartToggle && (
          <>
            <div className="week-start-toggle" role="group" aria-label="Inicio de semana">
              <button
                className={`week-start-btn ${weekStartsOn === 1 ? 'active' : ''}`}
                onClick={() => onWeekStartsOnChange(1)}
                aria-label="Semana empieza el lunes"
                aria-pressed={weekStartsOn === 1}
              >
                L
              </button>
              <button
                className={`week-start-btn ${weekStartsOn === 0 ? 'active' : ''}`}
                onClick={() => onWeekStartsOnChange(0)}
                aria-label="Semana empieza el domingo"
                aria-pressed={weekStartsOn === 0}
              >
                D
              </button>
            </div>

            {/* Toggle vista transpuesta */}
            <button
              className={`toolbar-btn toolbar-btn-icon ${isWeekTransposed ? 'active' : ''}`}
              onClick={() => onWeekTransposedChange(!isWeekTransposed)}
              aria-label={isWeekTransposed ? "Vista normal" : "Vista transpuesta"}
              title={isWeekTransposed ? "Cambiar a vista normal" : "Cambiar a vista transpuesta"}
            >
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
                <rect x="3" y="3" width="18" height="18" rx="2" />
                <line x1="3" y1="9" x2="21" y2="9" />
                <line x1="9" y1="21" x2="9" y2="9" />
              </svg>
            </button>
          </>
        )}

        {/* ViewSwitcher: Día/Semana/Mes/Año/Agenda */}
        <ViewSwitcher currentView={currentView} onViewChange={onViewChange} />

        {/* Slot Duration: Solo visible en vistas Día/Semana */}
        {showSlotDuration && (
          <>
            <svg className="toolbar-select-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
              <circle cx="12" cy="12" r="10" />
              <polyline points="12 6 12 12 16 14" />
            </svg>
            <select 
              className="toolbar-select"
              value={slotDuration} 
              onChange={(e) => onSlotDurationChange(Number(e.target.value))}
              aria-label="Duración de slots"
            >
              <option value={30}>30 min</option>
              <option value={45}>45 min</option>
              <option value={60}>1 hora</option>
              <option value={90}>1.5 horas</option>
            </select>
          </>
        )}
      </div>
    </div>
  );
};

export default CalendarToolbar;

