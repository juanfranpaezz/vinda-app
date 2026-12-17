import React from 'react';

/**
 * Selector de filtros opcionales para Professional Booking.
 * Solo se muestra si el profesional tiene >1 servicio O >1 sucursal.
 * 
 * @param {Object} props
 * @param {Array} props.services - Lista de servicios disponibles
 * @param {Array} props.branches - Lista de sucursales disponibles
 * @param {number|null} props.selectedServiceId - Servicio seleccionado (null = todos)
 * @param {number|null} props.selectedBranchId - Sucursal seleccionada (null = todas)
 * @param {Function} props.onServiceChange - Callback al cambiar servicio
 * @param {Function} props.onBranchChange - Callback al cambiar sucursal
 * @param {Function} props.onConfirm - Callback para confirmar filtros y continuar
 */
const FilterSelector = ({
  services = [],
  branches = [],
  selectedServiceId,
  selectedBranchId,
  onServiceChange,
  onBranchChange,
  onConfirm,
}) => {
  const hasMultipleServices = services && services.length > 1;
  const hasMultipleBranches = branches && branches.length > 1;

  return (
    <div className="filter-selector">
      <div className="filter-selector-intro">
        <h3 className="filter-selector-title">Opciones de Búsqueda</h3>
        <p className="filter-selector-description">
          Estos filtros te ayudarán a encontrar disponibilidad más fácilmente
        </p>
      </div>

      {/* Filtro de Servicio */}
      {hasMultipleServices && (
        <div className="filter-group">
          <label className="filter-label">
            Servicio {selectedServiceId ? '' : '(Todos)'}
          </label>
          <select
            className="filter-select"
            value={selectedServiceId || ''}
            onChange={(e) => onServiceChange(e.target.value ? parseInt(e.target.value) : null)}
          >
            <option value="">Todos los servicios</option>
            {services.map(service => (
              <option key={service.id} value={service.id}>
                {service.name} 
                {service.durationMinutes && ` (${service.durationMinutes} min)`}
              </option>
            ))}
          </select>
          {selectedServiceId && (
            <small className="filter-hint">
              Mostrando solo turnos de este servicio
            </small>
          )}
        </div>
      )}

      {/* Filtro de Sucursal */}
      {hasMultipleBranches && (
        <div className="filter-group">
          <label className="filter-label">
            Sucursal {selectedBranchId ? '' : '(Todas)'}
          </label>
          <select
            className="filter-select"
            value={selectedBranchId || ''}
            onChange={(e) => onBranchChange(e.target.value ? parseInt(e.target.value) : null)}
          >
            <option value="">Todas las sucursales</option>
            {branches.map(branch => (
              <option key={branch.id} value={branch.id}>
                {branch.name}
                {branch.city && ` - ${branch.city}`}
              </option>
            ))}
          </select>
          {selectedBranchId && (
            <small className="filter-hint">
              Mostrando solo turnos en esta sucursal
            </small>
          )}
        </div>
      )}

      {/* Mensaje si no hay filtros */}
      {!hasMultipleServices && !hasMultipleBranches && (
        <div className="filter-no-options">
          <p>Este profesional trabaja en una sola sucursal y ofrece un solo servicio.</p>
          <p>Continúa para ver la disponibilidad.</p>
        </div>
      )}

      {/* Botón de continuar */}
      <button 
        className="filter-confirm-btn"
        onClick={onConfirm}
      >
        Ver Disponibilidad
      </button>
    </div>
  );
};

export default FilterSelector;

