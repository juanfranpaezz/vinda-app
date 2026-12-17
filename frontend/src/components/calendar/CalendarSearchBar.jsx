import React, { useState } from 'react';
import './CalendarSearchBar.css';

const CalendarSearchBar = ({ onSearchChange, onFiltersChange, filters = {} }) => {
  const [searchTerm, setSearchTerm] = useState('');
  const [showFilters, setShowFilters] = useState(false);

  const handleSearchChange = (e) => {
    const value = e.target.value;
    setSearchTerm(value);
    onSearchChange(value);
  };

  const handleFilterChange = (filterName, value) => {
    const newFilters = { ...filters, [filterName]: value };
    onFiltersChange(newFilters);
  };

  const clearFilters = () => {
    setSearchTerm('');
    onSearchChange('');
    onFiltersChange({});
  };

  const hasActiveFilters = searchTerm || Object.values(filters).some(v => v && v !== 'all');

  return (
    <div className="calendar-search-bar">
      <div className="search-bar-main">
        <div className="search-input-wrapper">
          <span className="search-icon"></span>
          <input
            type="text"
            className="search-input"
            placeholder="Buscar por cliente, servicio o email..."
            value={searchTerm}
            onChange={handleSearchChange}
            aria-label="Buscar eventos"
          />
          {searchTerm && (
            <button 
              className="search-clear-btn"
              onClick={() => {
                setSearchTerm('');
                onSearchChange('');
              }}
              aria-label="Limpiar búsqueda"
            >
              ×
            </button>
          )}
        </div>

        <button
          className={`filters-toggle-btn ${showFilters ? 'active' : ''}`}
          onClick={() => setShowFilters(!showFilters)}
          aria-label="Mostrar filtros"
        >
          <span className="filter-icon"></span>
          Filtros
          {hasActiveFilters && <span className="filter-badge"></span>}
        </button>

        {hasActiveFilters && (
          <button
            className="clear-all-btn"
            onClick={clearFilters}
            aria-label="Limpiar todos los filtros"
          >
            Limpiar todo
          </button>
        )}
      </div>

      {showFilters && (
        <div className="search-filters-panel">
          {/* Filter by Status */}
          <div className="filter-group">
            <label htmlFor="filter-status" className="filter-label">
              Estado
            </label>
            <select
              id="filter-status"
              className="filter-select"
              value={filters.status || 'all'}
              onChange={(e) => handleFilterChange('status', e.target.value)}
            >
              <option value="all">Todos</option>
              <option value="Confirmado">Confirmado</option>
              <option value="Pendiente">Pendiente</option>
              <option value="Cancelado">Cancelado</option>
            </select>
          </div>

          {/* Filter by Service */}
          <div className="filter-group">
            <label htmlFor="filter-service" className="filter-label">
              Servicio
            </label>
            <select
              id="filter-service"
              className="filter-select"
              value={filters.service || 'all'}
              onChange={(e) => handleFilterChange('service', e.target.value)}
            >
              <option value="all">Todos</option>
              <option value="Consulta">Consulta</option>
              <option value="Sesión">Sesión</option>
              <option value="Terapia">Terapia</option>
              <option value="Evaluación">Evaluación</option>
            </select>
          </div>
        </div>
      )}
    </div>
  );
};

export default CalendarSearchBar;

