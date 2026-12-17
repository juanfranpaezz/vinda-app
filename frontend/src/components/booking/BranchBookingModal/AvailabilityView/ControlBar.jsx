import React from 'react';

/**
 * Barra de controles para filtros y configuración de disponibilidad
 */
const ControlBar = ({
  service,
  professionals,
  selectedProfessionalId,
  viewMode,
  showMyAgenda,
  hideConflicts,
  onChangeService,
  onProfessionalChange,
  onViewModeChange,
  onShowMyAgendaChange,
  onHideConflictsChange,
}) => {
  return (
    <div className="control-bar">
      {/* Chip de servicio seleccionado */}
      <div className="control-bar-row">
        <button 
          className="service-chip"
          onClick={onChangeService}
          title="Cambiar servicio"
        >
          Servicio: {service.name} <span className="chip-close"></span>
        </button>

        {/* Dropdown de profesional */}
        {/* FIX B1 (2026-05-16): ocultar opción "Asignación automática" cuando hay 1 solo
            profesional. Con un único candidato, "automático" no agrega valor (no hay nada
            que optimizar) y rompe dynamic slots V1 que requiere professionalId resuelto.
            Si hay 2+ profesionales sí mostramos la opción — el cliente decide. */}
        <div className="control-dropdown">
          <select
            value={selectedProfessionalId || ''}
            onChange={(e) => {
              const value = e.target.value;
              onProfessionalChange(value ? parseInt(value) : null);
            }}
            className="professional-select"
          >
            {professionals.length !== 1 && (
              <option value="">Asignación automática (optimiza disponibilidad)</option>
            )}
            {professionals.map(prof => (
              <option key={prof.id} value={prof.id}>
                {prof.fullName}
              </option>
            ))}
          </select>
        </div>
      </div>

      {/* Controles de vista y opciones */}
      <div className="control-bar-row">
        {/* Toggle de vista */}
        <div className="view-toggle">
          <button
            className={`view-toggle-btn ${viewMode === 'list' ? 'active' : ''}`}
            onClick={() => onViewModeChange('list')}
          >
            Lista
          </button>
          <button
            className={`view-toggle-btn ${viewMode === 'calendar' ? 'active' : ''}`}
            onClick={() => onViewModeChange('calendar')}
          >
            Calendario
          </button>
        </div>

        {/* Toggle Mi Agenda */}
        <label className="control-toggle">
          <input
            type="checkbox"
            checked={showMyAgenda}
            onChange={(e) => onShowMyAgendaChange(e.target.checked)}
          />
          <span>Mi agenda</span>
        </label>

        {/* Toggle Ocultar superposiciones */}
        <label className="control-toggle">
          <input
            type="checkbox"
            checked={hideConflicts}
            onChange={(e) => onHideConflictsChange(e.target.checked)}
          />
          <span>Ocultar superposiciones</span>
        </label>
      </div>
    </div>
  );
};

export default ControlBar;

