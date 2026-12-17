/**
 * Calendar Toolbar Component
 * Navigation and controls for the calendar
 */

import React from 'react';
import './CalendarToolbar.css';

/**
 * Calendar Toolbar
 * @param {Object} props - Toolbar props
 */
const CalendarToolbar = ({
  currentView,
  onViewChange,
  currentDate,
  onToday,
  onPrevious,
  onNext,
  onDateChange,
  density,
  onDensityChange,
  filters,
  onFiltersChange,
  canCreate,
  onCreateClick,
  responsive,
}) => {
  const viewOptions = [
    { value: 'week', label: 'Semana' },
    { value: 'day', label: 'Día' },
    { value: 'month', label: 'Mes' },
    { value: 'agenda', label: 'Agenda' },
    { value: 'resources', label: 'Recursos' },
  ];

  // Filter view options on mobile
  const availableViews = responsive.isMobile
    ? viewOptions.filter(v => ['day', 'agenda'].includes(v.value))
    : viewOptions;

  return (
    <div className={`calendar-toolbar ${responsive.breakpoint}`}>
      <div className="toolbar-left">
        {/* View Selector */}
        <select
          className="view-selector"
          value={currentView}
          onChange={(e) => onViewChange(e.target.value)}
        >
          {availableViews.map(option => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>

        {/* Navigation */}
        <div className="navigation-buttons">
          <button
            className="nav-button"
            onClick={onPrevious}
            aria-label="Anterior"
            title="Anterior"
          >
            ‹
          </button>
          <button
            className="nav-button today-button"
            onClick={onToday}
            aria-label="Hoy"
            title="Hoy"
          >
            Hoy
          </button>
          <button
            className="nav-button"
            onClick={onNext}
            aria-label="Siguiente"
            title="Siguiente"
          >
            ›
          </button>
        </div>

        {/* Date Display */}
        {!responsive.isMobile && (
          <div className="date-display">
            {currentDate.toLocaleDateString('es-AR', {
              weekday: 'long',
              year: 'numeric',
              month: 'long',
              day: 'numeric',
            })}
          </div>
        )}
      </div>

      <div className="toolbar-right">
        {/* Create Button */}
        {canCreate && onCreateClick && (
          <button
            className="create-button"
            onClick={onCreateClick}
            aria-label="Crear turno"
            title="Crear turno"
          >
            {responsive.isMobile ? '+' : '+ Crear Turno'}
          </button>
        )}

        {/* Filters — oculto hasta implementación */}
        {/* {onFiltersChange && (
          <button
            className="filters-button"
            onClick={() => {}}
            aria-label="Filtros"
            title="Próximamente"
            disabled
          >
            
          </button>
        )} */}
      </div>
    </div>
  );
};

export default CalendarToolbar;

