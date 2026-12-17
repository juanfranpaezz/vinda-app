import React, { useState, useRef, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { showToast } from '../utils/showToast';
import LoadingSpinner from './ui/LoadingSpinner';
import logger from '../utils/logger';
import './CompanyRoleSelector.css';

/**
 * Selector de empresa y rol para cambiar de contexto.
 * 
 * Permite al usuario cambiar entre diferentes empresas y roles
 * de forma segura y fluida.
 * 
 * Props:
 * - companies: Array de objetos {companyId, companyName, role}
 * - currentCompanyId: ID de la empresa actual
 * - currentRole: Rol actual ('OWNER', 'SUPERVISOR', 'PROFESSIONAL')
 * - onSwitch: Función callback (companyId, role) => Promise<string>
 */
const CompanyRoleSelector = ({ companies, currentCompanyId, currentRole, onSwitch }) => {
  const [isOpen, setIsOpen] = useState(false);
  const [switching, setSwitching] = useState(false);
  const dropdownRef = useRef(null);
  const navigate = useNavigate();

  // Cerrar dropdown al hacer click fuera
  useEffect(() => {
    const handleClickOutside = (event) => {
      if (dropdownRef.current && !dropdownRef.current.contains(event.target)) {
        setIsOpen(false);
      }
    };

    if (isOpen) {
      document.addEventListener('mousedown', handleClickOutside);
    }

    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
    };
  }, [isOpen]);

  // Agrupar empresas por companyId (enfoque funcional)
  const companiesList = [...new Map(
    companies.map(c => [
      c.companyId,
      {
        companyId: c.companyId,
        companyName: c.companyName,
        roles: companies
          .filter(comp => comp.companyId === c.companyId)
          .map(comp => comp.role)
      }
    ])
  ).values()];

  // Obtener empresa y rol actual
  const currentCompany = companies.find(c => 
    c.companyId === currentCompanyId && c.role === currentRole
  );

  // Traducir roles
  const translateRole = (role) => {
    switch(role) {
      case 'OWNER': return 'Propietario';
      case 'SUPERVISOR': return 'Coordinador/a';
      case 'PROFESSIONAL': return 'Profesional';
      default: return role;
    }
  };

  // Verificar si solo hay una opción (una empresa con un solo rol)
  // CORREGIDO: Esto debería verificar el array original de companies, no companiesList
  const hasOnlyOneOption = companies.length === 1;
  

  // Manejar cambio de contexto
  const handleSwitch = async (companyId, role) => {
    if (companyId === currentCompanyId && role === currentRole) {
      setIsOpen(false);
      return;
    }

    setSwitching(true);
    try {
      const redirectPath = await onSwitch(companyId, role);
      setIsOpen(false);
      
      // Navegar a la ruta correspondiente
      if (redirectPath) {
        navigate(redirectPath);
      }
    } catch (error) {
      logger.error('Error al cambiar contexto', error);
      showToast('Error al cambiar de contexto. Por favor, intenta nuevamente.', 'error');
    } finally {
      setSwitching(false);
    }
  };

  // Si solo hay una opción, mostrar como tarjeta informativa
  if (hasOnlyOneOption) {
    return (
      <div className="company-role-selector single-option">
        <div className="selector-card">
          <div className="selector-content">
            <span className="company-name">
              {currentCompany?.companyName || 'Sin empresa'}
            </span>
            <span className="role-badge" data-role={currentRole}>
              {currentRole ? translateRole(currentRole) : ''}
            </span>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="company-role-selector" ref={dropdownRef}>
      <button
        className="selector-button"
        onClick={() => setIsOpen(!isOpen)}
        disabled={switching}
      >
        <div className="selector-content">
          <span className="company-name">
            {currentCompany?.companyName || 'Seleccionar empresa'}
          </span>
          <span className="role-badge" data-role={currentRole}>
            {currentRole ? translateRole(currentRole) : ''}
          </span>
        </div>
        <span className="dropdown-arrow">{isOpen ? '▲' : '▼'}</span>
      </button>

      {isOpen && (
        <div className="selector-dropdown">
          {companiesList.length === 0 ? (
            <div className="dropdown-empty">
              No tenés empresas asignadas
            </div>
          ) : (
            companiesList.map((company) => (
              <div key={company.companyId} className="dropdown-company-group">
                <div className="dropdown-company-name">{company.companyName}</div>
                {company.roles.map((role) => (
                  <button
                    key={`${company.companyId}-${role}`}
                    className={`dropdown-role-item ${
                      company.companyId === currentCompanyId && role === currentRole
                        ? 'active'
                        : ''
                    }`}
                    onClick={() => handleSwitch(company.companyId, role)}
                    disabled={switching}
                  >
                    <span className="role-badge" data-role={role}>
                      {translateRole(role)}
                    </span>
                    {company.companyId === currentCompanyId && role === currentRole && (
                      <span className="active-indicator"></span>
                    )}
                  </button>
                ))}
              </div>
            ))
          )}
        </div>
      )}

      {switching && (
        <div className="switching-overlay">
          <LoadingSpinner />
          <span>Cambiando contexto...</span>
        </div>
      )}
    </div>
  );
};

export default CompanyRoleSelector;

