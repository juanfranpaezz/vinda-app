import React, { useMemo } from 'react';
import { format, parseISO, isToday, isTomorrow, isYesterday } from 'date-fns';
import { es } from 'date-fns/locale';
import { getAppointmentStatusLabel } from '../../utils/statusLabels';
import './AgendaView.css';

const AgendaView = ({ appointments, onSlotClick }) => {
  // Agrupar eventos por fecha
  const groupedAppointments = useMemo(() => {
    const groups = {};
    
    appointments.forEach(apt => {
      const date = apt.date;
      if (!groups[date]) {
        groups[date] = [];
      }
      groups[date].push(apt);
    });

    // Ordenar por fecha
    const sortedDates = Object.keys(groups).sort();
    
    return sortedDates.map(date => ({
      date,
      appointments: groups[date].sort((a, b) => a.start.localeCompare(b.start))
    }));
  }, [appointments]);

  const getDateLabel = (dateStr) => {
    const date = parseISO(dateStr);
    
    if (isToday(date)) {
      return `Hoy - ${format(date, 'EEEE d MMMM', { locale: es })}`;
    }
    if (isTomorrow(date)) {
      return `Mañana - ${format(date, 'EEEE d MMMM', { locale: es })}`;
    }
    if (isYesterday(date)) {
      return `Ayer - ${format(date, 'EEEE d MMMM', { locale: es })}`;
    }
    
    return format(date, "EEEE d 'de' MMMM 'de' yyyy", { locale: es });
  };

  const handleEventClick = (apt) => {
    if (apt.isPrivateSlot) return;
    onSlotClick({
      ...apt,
      startTime: apt.start,
      endTime: apt.end,
    }, 'booked');
  };

  if (groupedAppointments.length === 0) {
    return (
      <div className="agenda-view-empty">
        <div className="empty-icon"></div>
        <h3>No hay eventos</h3>
        <p>No se encontraron eventos para mostrar</p>
      </div>
    );
  }

  return (
    <div className="agenda-view-container">
      {groupedAppointments.map(({ date, appointments }) => (
        <div key={date} className="agenda-day-group">
          <div className="agenda-date-header">
            <h3 className="agenda-date-title">{getDateLabel(date)}</h3>
            <span className="agenda-event-count">
              {appointments.length} evento{appointments.length !== 1 ? 's' : ''}
            </span>
          </div>

          <div className="agenda-events-list">
            {appointments.map((apt, idx) => (
              <div
                key={apt.id || idx}
                className={`agenda-event-item${apt.isPrivateSlot ? ' agenda-event-item--private' : ''}`}
                onClick={() => handleEventClick(apt)}
                role={apt.isPrivateSlot ? undefined : 'button'}
                tabIndex={apt.isPrivateSlot ? undefined : 0}
                onKeyDown={(e) => {
                  if (apt.isPrivateSlot) return;
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    handleEventClick(apt);
                  }
                }}
                style={apt.isPrivateSlot ? { cursor: 'default', opacity: 0.65 } : undefined}
              >
                <div className="agenda-event-time">
                  <span className="time-start">{apt.start}</span>
                  <span className="time-separator">-</span>
                  <span className="time-end">{apt.end}</span>
                </div>

                {apt.isPrivateSlot ? (
                  <div className="agenda-event-details agenda-event-details--private">
                    <span className="agenda-private-label"> Turno privado</span>
                  </div>
                ) : (
                  <div className="agenda-event-details">
                    <div className="agenda-event-header">
                      <span className="event-client">{apt.client}</span>
                      <span className={`event-status status-${apt.status?.toLowerCase()}`}>
                        {getAppointmentStatusLabel(apt.status)}
                      </span>
                    </div>
                    
                    <div className="agenda-event-service">{apt.service}</div>

                    {apt.familyTag && (
                      <div className="agenda-event-family-tag">{apt.familyTag}</div>
                    )}
                    
                    {apt.email && (
                      <div className="agenda-event-email">{apt.email}</div>
                    )}
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>
      ))}
    </div>
  );
};

export default AgendaView;

