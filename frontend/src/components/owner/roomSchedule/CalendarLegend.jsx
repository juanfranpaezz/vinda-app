import React from 'react';
import './roomSchedule.css';

/**
 * Color legend for the calendar preview.
 * Shows: existing slots (gray), new slots (green), holidays (striped yellow) if any.
 */
const CalendarLegend = ({ blockedDatesSet, newSlotLabel = 'Nuevos turnos (preview)' }) => (
  <div className="cl-legend">
    <div className="cl-item">
      <div className="cl-swatch cl-swatch--existing" />
      <span>Turnos existentes</span>
    </div>
    <div className="cl-item">
      <div className="cl-swatch cl-swatch--new" />
      <span>{newSlotLabel}</span>
    </div>
    {blockedDatesSet && blockedDatesSet.size > 0 && (
      <div className="cl-item">
        <div className="cl-swatch cl-swatch--holiday" />
        <span>Feriado / día bloqueado</span>
      </div>
    )}
  </div>
);

export default CalendarLegend;
