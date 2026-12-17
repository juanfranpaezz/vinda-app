import React, { useMemo } from 'react';
import { format } from 'date-fns';
import { es } from 'date-fns/locale';
import { getAppointmentStatusLabel } from '../../utils/statusLabels';
import './ResourcesMultiView.css';

const ResourcesMultiView = ({ resources = [], appointments, currentDate, onSlotClick }) => {
  // Agrupar eventos por recurso
  const appointmentsByResource = useMemo(() => {
    const grouped = {};
    
    resources.forEach(resource => {
      grouped[resource.id] = appointments.filter(
        apt => apt.resourceId === resource.id
      );
    });

    return grouped;
  }, [resources, appointments]);

  if (resources.length === 0) {
    return (
      <div className="resources-multi-view-empty">
        <div className="empty-icon"></div>
        <h3>No hay recursos configurados</h3>
        <p>Agregá profesionales o salas para usar esta vista</p>
      </div>
    );
  }

  const handleEventClick = (apt) => {
    onSlotClick({
      ...apt,
      startTime: apt.start,
      endTime: apt.end,
    }, 'booked');
  };

  return (
    <div className="resources-multi-view-container">
      <div className="resources-multi-view-header">
        <h2 className="view-title">
          {format(currentDate, "EEEE d 'de' MMMM", { locale: es })}
        </h2>
      </div>

      <div className="resources-grid">
        {resources.map(resource => (
          <div key={resource.id} className="resource-column">
            <div className="resource-header">
              <div className="resource-avatar" style={{ background: resource.color || '#0f3a5a' }}>
                {resource.name.charAt(0)}
              </div>
              <div className="resource-info">
                <h3 className="resource-name">{resource.name}</h3>
                <p className="resource-type">{resource.type || 'Profesional'}</p>
              </div>
              <span className="resource-event-count">
                {appointmentsByResource[resource.id]?.length || 0}
              </span>
            </div>

            <div className="resource-events">
              {appointmentsByResource[resource.id]?.length > 0 ? (
                appointmentsByResource[resource.id]
                  .sort((a, b) => a.start.localeCompare(b.start))
                  .map((apt, idx) => (
                    <div
                      key={apt.id || idx}
                      className="resource-event-card"
                      onClick={() => handleEventClick(apt)}
                      role="button"
                      tabIndex={0}
                    >
                      <div className="event-time">
                        {apt.start} - {apt.end}
                      </div>
                      <div className="event-client">{apt.client}</div>
                      <div className="event-service">{apt.service}</div>
                      <span className={`event-status status-${apt.status?.toLowerCase()}`}>
                        {getAppointmentStatusLabel(apt.status)}
                      </span>
                    </div>
                  ))
              ) : (
                <div className="resource-empty">
                  Sin eventos programados
                </div>
              )}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
};

export default ResourcesMultiView;

