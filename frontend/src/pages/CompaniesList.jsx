import React, { useState, useEffect, useMemo } from 'react';
import { publicCompaniesAPI } from '../services/api/publicCompaniesAPI';
import CompanyCard from '../components/CompanyCard';
import Input from '../components/ui/Input';
import { LoadingSpinnerBlock } from '../components/ui/LoadingSpinner';
import { showToast } from '../utils/showToast';
import logger from '../utils/logger';
import './CompaniesList.css';

/**
 * Hook personalizado para filtrar empresas localmente.
 */
const useFilteredCompanies = (companies, searchTerm, location) => {
  return useMemo(() => {
    if (!Array.isArray(companies)) {
      return [];
    }

    let filtered = companies;

    if (searchTerm && searchTerm.trim()) {
      const lowerSearch = searchTerm.toLowerCase().trim();
      filtered = filtered.filter((company) =>
        company.name?.toLowerCase().includes(lowerSearch) ||
        company.legalName?.toLowerCase().includes(lowerSearch) ||
        company.description?.toLowerCase().includes(lowerSearch)
      );
    }

    if (location && location.trim()) {
      const lowerLocation = location.toLowerCase().trim();
      filtered = filtered.filter((company) =>
        company.branches?.some((branch) =>
          branch.address?.toLowerCase().includes(lowerLocation) ||
          branch.name?.toLowerCase().includes(lowerLocation)
        )
      );
    }

    return filtered;
  }, [companies, searchTerm, location]);
};

const CompaniesList = () => {
  const [companies, setCompanies] = useState([]);
  const [searchTerm, setSearchTerm] = useState('');
  const [location, setLocation] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Filtrar localmente para mejor UX
  const filteredCompanies = useFilteredCompanies(companies, searchTerm, location);

  useEffect(() => {
    loadCompanies();
  }, []);

  const loadCompanies = async () => {
    try {
      setLoading(true);
      setError('');
      const data = await publicCompaniesAPI.getAll();
      // Backend returns Spring Page object { content: [...], totalElements, ... }
      // Extract the array from .content; fallback to data itself if it's already an array
      const companiesArray = Array.isArray(data) ? data : (data?.content || []);
      setCompanies(companiesArray);
    } catch (err) {
      const errorMessage = err.message || 'Error al cargar empresas. Por favor, intenta nuevamente.';
      setError(errorMessage);
      showToast('Error al cargar empresas', 'error');
      logger.error('Error loading companies', err);
    } finally {
      setLoading(false);
    }
  };

  if (loading) {
    return (
      <div className="companies-list">
        <h1 className="companies-list__title">Negocios</h1>
        <div className="companies-list__loading">
          <LoadingSpinnerBlock minHeight="240px" />
        </div>
      </div>
    );
  }

  return (
    <div className="companies-list">
      <h1 className="companies-list__title">Negocios</h1>
      <p className="companies-list__subtitle">
        Explorá negocios y reservá turnos
      </p>

      {error && (
        <div className="companies-list__error">
          <span>{error}</span>
        </div>
      )}

      <div className="companies-list__search">
        <Input
          label="Buscar negocio"
          type="text"
          name="search"
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
          placeholder="Buscar por nombre..."
        />
        <Input
          label="Ubicación"
          type="text"
          name="location"
          value={location}
          onChange={(e) => setLocation(e.target.value)}
          placeholder="Ciudad o dirección..."
        />
      </div>

      {filteredCompanies.length === 0 ? (
        <div className="companies-list__empty">
          <h2 className="companies-list__empty-title">
            {searchTerm || location ? 'No se encontraron negocios' : 'No hay negocios disponibles'}
          </h2>
          <p>
            {searchTerm || location
              ? 'Intentá con otros términos de búsqueda'
              : 'Aún no hay negocios registrados en el sistema'}
          </p>
        </div>
      ) : (
        <div className="companies-list__grid">
          {filteredCompanies.map((company) => (
            <CompanyCard key={company.id} company={company} />
          ))}
        </div>
      )}
    </div>
  );
};

export default CompaniesList;
