import React from 'react';
import './BatchCard.css';

/**
 * Card para mostrar información completa de un batch de horarios.
 * Muestra todas las características usadas para crear los appointments.
 * @param {boolean} simplified - Si true, oculta los botones de editar/eliminar
 */
const BatchCard = ({ batch, onEdit, onDelete, simplified = false }) => {
  const formatDate = (dateStr) => {
    if (!dateStr) return 'N/A';
    return new Date(dateStr).toLocaleDateString('es-AR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric'
    });
  };

  const formatTime = (timeStr) => {
    if (!timeStr) return 'N/A';
    return timeStr.substring(0, 5); // HH:mm
  };

  const getDayName = (weekday) => {
    const days = {
      'MONDAY': 'Lun',
      'TUESDAY': 'Mar',
      'WEDNESDAY': 'Mié',
      'THURSDAY': 'Jue',
      'FRIDAY': 'Vie',
      'SATURDAY': 'Sáb',
      'SUNDAY': 'Dom'
    };
    return days[weekday] || weekday;
  };

  const getStatusColor = () => {
    const bookedPercent = batch.totalAppointments > 0
      ? (batch.bookedAppointments / batch.totalAppointments) * 100
      : 0;

    if (bookedPercent >= 80) return '#16a34a'; // Verde oscuro
    if (bookedPercent >= 50) return '#eab308'; // Amarillo
    return '#0f3a5a'; // Azul (muchos disponibles)
  };

  return (
    <div className="batch-card">
      <div className="batch-card-header">
        <div className="batch-card-title-section">
          <h3 className="batch-card-title">{batch.batchName || 'Sin nombre'}</h3>
          {!simplified && (
            <span className="batch-card-date">
              Creado: {formatDate(batch.batchCreatedAt)}
            </span>
          )}
        </div>
        {!simplified && onEdit && onDelete && (
          <div className="batch-card-actions">
            <button
              className="batch-card-btn batch-card-btn-edit"
              onClick={() => onEdit(batch)}
              title="Editar conjunto"
            >
               Editar
            </button>
            <button
              className="batch-card-btn batch-card-btn-delete"
              onClick={() => onDelete(batch)}
              title="Eliminar conjunto"
            >
               Eliminar
            </button>
          </div>
        )}
      </div>

      <div className="batch-card-body">
        {/* Sección: Horario de trabajo */}
        <div className="batch-info-section">
          <h4 className="batch-info-title"> Horario</h4>
          <div className="batch-info-grid">
            <div className="batch-info-item">
              <span className="batch-info-label">Desde:</span>
              <span className="batch-info-value">{formatTime(batch.startTime)}</span>
            </div>
            <div className="batch-info-item">
              <span className="batch-info-label">Hasta:</span>
              <span className="batch-info-value">{formatTime(batch.endTime)}</span>
            </div>
          </div>
        </div>

        {/* Sección: Configuración de turnos - OCULTAR en modo simplified */}
        {!simplified && (
          <div className="batch-info-section">
            <h4 className="batch-info-title"> Configuración</h4>
            <div className="batch-info-grid">
              <div className="batch-info-item">
                <span className="batch-info-label">Duración turno:</span>
                <span className="batch-info-value">{batch.slotDurationMinutes} min</span>
              </div>
              <div className="batch-info-item">
                <span className="batch-info-label">Descanso:</span>
                <span className="batch-info-value">{batch.breakDurationMinutes || 0} min</span>
              </div>
            </div>
          </div>
        )}

        {/* Sección: Vigencia */}
        <div className="batch-info-section">
          <h4 className="batch-info-title"> Vigencia</h4>
          <div className="batch-info-grid">
            <div className="batch-info-item">
              <span className="batch-info-label">Desde:</span>
              <span className="batch-info-value">{formatDate(batch.validFrom)}</span>
            </div>
            <div className="batch-info-item">
              <span className="batch-info-label">Hasta:</span>
              <span className="batch-info-value">{formatDate(batch.validUntil)}</span>
            </div>
          </div>
        </div>

        {/* Sección: Días de la semana */}
        <div className="batch-info-section">
          <h4 className="batch-info-title"> Días</h4>
          <div className="batch-days-grid">
            {batch.daysOfWeek && batch.daysOfWeek.map((day) => (
              <span key={day} className="batch-day-badge">
                {getDayName(day)}
              </span>
            ))}
          </div>
        </div>

        {/* Sección: Profesionales asignados */}
        {batch.assignedProfessionalNames && batch.assignedProfessionalNames.length > 0 && (
          <div className="batch-info-section">
            <h4 className="batch-info-title"> Profesionales</h4>
            <div className="batch-professionals-list">
              {batch.assignedProfessionalNames.map((name, index) => (
                <span key={index} className="batch-professional-badge">
                  {name}
                </span>
              ))}
            </div>
          </div>
        )}

        {/* Sección: Aptitud Requerida (si existe) */}
        {/*  V17: Eliminado - qualificationName reemplazado por serviceName (si se implementa en el futuro) */}

        {/* Sección: Estadísticas - OCULTAR en modo simplified */}
        {!simplified && (
          <div className="batch-info-section">
            <h4 className="batch-info-title"> Estadísticas</h4>
            <div className="batch-stats">
              <div className="batch-stat">
                <span className="batch-stat-value" style={{ color: getStatusColor() }}>
                  {batch.totalAppointments}
                </span>
                <span className="batch-stat-label">Total</span>
              </div>
              <div className="batch-stat">
                <span className="batch-stat-value batch-stat-value--available">
                  {batch.availableAppointments}
                </span>
                <span className="batch-stat-label">Disponibles</span>
              </div>
              <div className="batch-stat">
                <span className="batch-stat-value batch-stat-value--booked">
                  {batch.bookedAppointments}
                </span>
                <span className="batch-stat-label">Reservados</span>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

export default BatchCard;

