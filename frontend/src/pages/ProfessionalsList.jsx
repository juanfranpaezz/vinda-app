import React, { useState, useEffect, useMemo } from 'react';
import { publicProfessionalsAPI } from '../services/api/publicProfessionalsAPI';
import ProfessionalCard from '../components/ProfessionalCard';
import Input from '../components/ui/Input';
import { LoadingSpinnerBlock } from '../components/ui/LoadingSpinner';
import { showToast } from '../utils/showToast';
import logger from '../utils/logger';

/**
 * Hook personalizado para filtrar profesionales.
 * Aplica Single Responsibility Principle - separa la lógica de filtrado.
 * 
 * @param {Array} professionals - Lista de profesionales
 * @param {string} searchTerm - Término de búsqueda
 * @returns {Array} Lista filtrada de profesionales
 */
const useFilteredProfessionals = (professionals, searchTerm) => {
  return useMemo(() => {
    if (!Array.isArray(professionals)) {
      return [];
    }
    if (!searchTerm.trim()) {
      return professionals;
    }
    const lowerSearchTerm = searchTerm.toLowerCase();
    return professionals.filter((prof) =>
      prof.fullName?.toLowerCase().includes(lowerSearchTerm) ||
      prof.bio?.toLowerCase().includes(lowerSearchTerm)
    );
  }, [professionals, searchTerm]);
};

const ProfessionalsList = () => {
  const [professionals, setProfessionals] = useState([]);
  const [searchTerm, setSearchTerm] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Usar hook personalizado para filtrado (memoizado para performance)
  const filteredProfessionals = useFilteredProfessionals(professionals, searchTerm);

  useEffect(() => {
    loadProfessionals();
  }, []);

  const loadProfessionals = async () => {
    try {
      setLoading(true);
      setError('');
      const data = await publicProfessionalsAPI.getAll();
      setProfessionals(data || []);
    } catch (err) {
      const errorMessage = err.message || 'Error al cargar profesionales. Por favor, intenta nuevamente.';
      setError(errorMessage);
      showToast('Error al cargar profesionales', 'error');
      logger.error('Error loading professionals', err);
    } finally {
      setLoading(false);
    }
  };

  const containerStyle = {
    maxWidth: '1200px',
    margin: '0 auto',
    padding: '2rem 1rem',
  };

  const titleStyle = {
    fontSize: '1.75rem',
    fontWeight: '700',
    color: '#000000',
    marginBottom: '2rem',
    textTransform: 'uppercase',
    letterSpacing: '1px',
  };

  const searchContainerStyle = {
    marginBottom: '2rem',
  };

  const gridStyle = {
    display: 'grid',
    gridTemplateColumns: 'repeat(auto-fill, minmax(300px, 1fr))',
    gap: '1.5rem',
  };

  const emptyStateStyle = {
    textAlign: 'center',
    padding: '3rem 1rem',
    color: '#737373',
  };

  const emptyTitleStyle = {
    fontSize: '1.25rem',
    fontWeight: '600',
    marginBottom: '0.5rem',
    color: '#000000',
  };

  const loadingStyle = {
    textAlign: 'center',
    padding: '3rem 1rem',
    color: '#737373',
  };

  const errorStyle = {
    backgroundColor: '#f5f5f5',
    border: '1px solid #000000',
    color: '#000000',
    padding: '1rem',
    borderRadius: '4px',
    marginBottom: '1.5rem',
    fontSize: '0.875rem',
    fontWeight: '500',
    display: 'flex',
    alignItems: 'center',
    gap: '0.75rem',
  };

  if (loading) {
    return (
      <div style={containerStyle}>
        <h1 style={titleStyle}>Profesionales</h1>
        <div style={loadingStyle}>
          <LoadingSpinnerBlock minHeight="240px" />
        </div>
      </div>
    );
  }

  return (
    <div style={containerStyle}>
      <h1 style={titleStyle}>Profesionales</h1>

      {error && (
        <div style={errorStyle}>
          <span></span>
          <span>{error}</span>
        </div>
      )}

      <div style={searchContainerStyle}>
        <Input
          label="Buscar profesional"
          type="text"
          name="search"
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
          placeholder="Buscar por nombre o especialidad..."
        />
      </div>

      {filteredProfessionals.length === 0 ? (
        <div style={emptyStateStyle}>
          <h2 style={emptyTitleStyle}>
            {searchTerm ? 'No se encontraron profesionales' : 'No hay profesionales disponibles'}
          </h2>
          <p>
            {searchTerm
              ? 'Intenta con otro término de búsqueda'
              : 'Aún no hay profesionales registrados en el sistema'}
          </p>
        </div>
      ) : (
        <div style={gridStyle}>
          {filteredProfessionals.map((professional) => (
            <ProfessionalCard key={professional.id} professional={professional} />
          ))}
        </div>
      )}
    </div>
  );
};

export default ProfessionalsList;

