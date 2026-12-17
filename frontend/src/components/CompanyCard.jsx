import React from 'react';
import { useNavigate } from 'react-router-dom';
import Card from './ui/Card';
import Button from './ui/Button';
import './CompanyCard.css';

/**
 * CompanyCard - Tarjeta para mostrar información de una empresa.
 * Similar a ProfessionalCard pero para empresas.
 */
const CompanyCard = ({ company }) => {
  const navigate = useNavigate();

  const handleViewDetails = () => {
    navigate(`/company/${company.id}`);
  };

  const handleBookAppointment = () => {
    // Si la empresa tiene una sola sucursal y una sola sala, ir directo
    if (company.branches?.length === 1 && company.branches[0].rooms?.length === 1) {
      const roomId = company.branches[0].rooms[0].id;
      navigate(`/client/select-slot/${roomId}?type=room`);
    } else {
      // Ir al perfil de la empresa para que seleccione sucursal/sala
      navigate(`/company/${company.id}`);
    }
  };

  // Calcular stats
  const totalBranches = company.branches?.length || 0;
  const totalRooms = company.branches?.reduce((sum, branch) =>
    sum + (branch.rooms?.length || 0), 0) || 0;
  const totalProfessionals = company.totalProfessionals || 0;

  return (
    <Card className="company-card">
      <h3 className="company-card__title" onClick={handleViewDetails}>
        {company.name}
      </h3>

      {company.legalName && company.legalName !== company.name && (
        <div className="company-card__legal-name">
          {company.legalName}
        </div>
      )}

      {company.description && (
        <p className="company-card__description">
          {company.description}
        </p>
      )}

      <div className="company-card__stats">
        <div className="company-card__stat">
          <span className="company-card__stat-label">Sucursales</span>
          <span className="company-card__stat-value">{totalBranches}</span>
        </div>
        <div className="company-card__stat">
          <span className="company-card__stat-label">Espacios</span>
          <span className="company-card__stat-value">{totalRooms}</span>
        </div>
        <div className="company-card__stat">
          <span className="company-card__stat-label">Profesionales</span>
          <span className="company-card__stat-value">{totalProfessionals}</span>
        </div>
      </div>

      <div className="company-card__actions">
        <Button
          onClick={handleBookAppointment}
          style={{ flex: 1 }}
        >
          Sacar Turno
        </Button>
        <Button
          variant="secondary"
          onClick={handleViewDetails}
          style={{ flex: 1 }}
        >
          Ver Detalles
        </Button>
      </div>
    </Card>
  );
};

export default CompanyCard;
