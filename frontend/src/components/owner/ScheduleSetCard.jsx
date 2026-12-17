import React from 'react';
import './ScheduleSetCard.css';

/**
 * Tarjeta visual para mostrar un Grupo de Horarios
 * Muestra resumen de la configuración: nombre, fechas, días, duración de turno
 */
const ScheduleSetCard = ({ 
  scheduleSet, 
  isSelected = false,
  onClick,
  onEdit,
  onDuplicate,
  onToggleActive,
  onDelete
}) => {
  // Formatear días de la semana
  const formatDaysOfWeek = (days) => {
    if (!days || days.length === 0) return 'Sin días';
    const dayNames = ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'];
    return days.map(d => dayNames[d - 1]).join(', ');
  };

  // Formatear fecha
  const formatDate = (dateStr) => {
    if (!dateStr) return '-';
    const date = new Date(dateStr);
    return date.toLocaleDateString('es-AR', { 
      day: '2-digit', 
      month: '2-digit', 
      year: 'numeric' 
    });
  };

  const handleCardClick = (e) => {
    // Evitar que el click en botones de acción active el card
    if (e.target.closest('.card-actions')) return;
    if (onClick) onClick(scheduleSet);
  };

  return (
    <div 
      className={`schedule-set-card ${isSelected ? 'selected' : ''} ${!scheduleSet.isActive ? 'inactive' : ''}`}
      onClick={handleCardClick}
    >
      {/* Header */}
      <div className="card-header">
        <div className="card-title-group">
          <h4 className="card-title">{scheduleSet.name}</h4>
          {scheduleSet.level && (
            <span className="level-badge">{scheduleSet.level}</span>
          )}
          {!scheduleSet.isActive && (
            <span className="inactive-badge">Inactivo</span>
          )}
        </div>
        <div className="card-actions">
          <button
            className="action-btn"
            onClick={(e) => {
              e.stopPropagation();
              onEdit?.(scheduleSet);
            }}
            title="Editar"
          >
            
          </button>
          <button
            className="action-btn"
            onClick={(e) => {
              e.stopPropagation();
              onDuplicate?.(scheduleSet);
            }}
            title="Duplicar"
          >
            
          </button>
          <button
            className="action-btn"
            onClick={(e) => {
              e.stopPropagation();
              onToggleActive?.(scheduleSet);
            }}
            title={scheduleSet.isActive ? 'Desactivar' : 'Activar'}
          >
            {scheduleSet.isActive ? '' : '▶'}
          </button>
          <button
            className="action-btn delete"
            onClick={(e) => {
              e.stopPropagation();
              onDelete?.(scheduleSet);
            }}
            title="Eliminar"
          >
            
          </button>
        </div>
      </div>

      {/* Description */}
      {scheduleSet.description && (
        <p className="card-description">{scheduleSet.description}</p>
      )}

      {/* Info Grid */}
      <div className="card-info-grid">
        <div className="info-item">
          <span className="info-label"> Duración:</span>
          <span className="info-value">{scheduleSet.slotDurationMinutes} min</span>
        </div>
        <div className="info-item">
          <span className="info-label"> Días:</span>
          <span className="info-value">{formatDaysOfWeek(scheduleSet.daysOfWeek)}</span>
        </div>
        <div className="info-item">
          <span className="info-label"> Desde:</span>
          <span className="info-value">{formatDate(scheduleSet.validFrom)}</span>
        </div>
        <div className="info-item">
          <span className="info-label"> Hasta:</span>
          <span className="info-value">{formatDate(scheduleSet.validUntil)}</span>
        </div>
      </div>

      {/* Stats Footer */}
      <div className="card-footer">
        <span className="schedule-count">
          {scheduleSet.totalSchedules || 0} horarios generados
        </span>
        <span className="created-date">
          Creado: {formatDate(scheduleSet.createdAt)}
        </span>
      </div>
    </div>
  );
};

export default ScheduleSetCard;
