/**
 * ViewSwitcher Component
 * 
 * Segmented control para cambiar entre vistas de calendario (Día/Semana/Mes/Año)
 * Inspirado en Google Calendar y Outlook
 */

import React from 'react';
import { CALENDAR_VIEWS, VIEW_LABELS } from '../../config/calendarViewConfig';
import './ViewSwitcher.css';

const ViewSwitcher = ({ currentView, onViewChange, hideAgenda = false }) => {
  // Vistas de calendario (sin agenda cuando hideAgenda=true)
  const calendarViews = [
    CALENDAR_VIEWS.DAY,
    CALENDAR_VIEWS.WEEK,
    CALENDAR_VIEWS.MONTH,
    CALENDAR_VIEWS.YEAR,
  ];

  return (
    <div className="view-switcher" role="tablist" aria-label="Selector de vista de calendario">
      {/* Vistas de calendario */}
      <div className="view-switcher-group">
        {calendarViews.map((view) => (
          <button
            key={view}
            className={`view-switcher-btn ${currentView === view ? 'active' : ''}`}
            onClick={() => onViewChange(view)}
            role="tab"
            aria-selected={currentView === view}
            aria-label={`Vista ${VIEW_LABELS[view]}`}
            tabIndex={currentView === view ? 0 : -1}
          >
            {VIEW_LABELS[view]}
          </button>
        ))}
      </div>

      {/* Vista de agenda - solo si no está oculta (top-level "Hoy" tab ya sirve de agenda) */}
      {!hideAgenda && (
        <>
          <div className="view-switcher-divider" />
          <div className="view-switcher-group">
            <button
              className={`view-switcher-btn ${currentView === CALENDAR_VIEWS.AGENDA ? 'active' : ''}`}
              onClick={() => onViewChange(CALENDAR_VIEWS.AGENDA)}
              role="tab"
              aria-selected={currentView === CALENDAR_VIEWS.AGENDA}
              aria-label={`Vista ${VIEW_LABELS[CALENDAR_VIEWS.AGENDA]}`}
              tabIndex={currentView === CALENDAR_VIEWS.AGENDA ? 0 : -1}
            >
              {VIEW_LABELS[CALENDAR_VIEWS.AGENDA]}
            </button>
          </div>
        </>
      )}
    </div>
  );
};

export default ViewSwitcher;

