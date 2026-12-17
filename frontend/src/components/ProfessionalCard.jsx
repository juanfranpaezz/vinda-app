import React from 'react';
import { Link } from 'react-router-dom';
import Card from './ui/Card';
import Button from './ui/Button';
import './ProfessionalCard.css';

/**
 * Componente de tarjeta para mostrar información de un profesional.
 * Aplica Single Responsibility Principle - solo muestra información del profesional.
 */
const ProfessionalCard = ({ professional }) => {
  const getInitials = (name) => {
    if (!name) return '?';
    const parts = name.trim().split(' ');
    if (parts.length >= 2) {
      return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
    }
    return name.substring(0, 2).toUpperCase();
  };

  const hasSchedule = professional.schedule && professional.schedule.length > 0 &&
                      professional.schedule.some(s => s.isActive);

  return (
    <div className="pc-wrapper">
      <Card>
        <div className="pc-header">
          <div className="pc-avatar">
            {professional.avatarUrl ? (
              <img
                src={professional.avatarUrl}
                alt={professional.fullName}
                className="pc-avatar-img"
              />
            ) : (
              <span>{getInitials(professional.fullName)}</span>
            )}
          </div>
          <div className="pc-info">
            <h3 className="pc-name">{professional.fullName || 'Profesional'}</h3>
          </div>
        </div>
        {professional.bio ? (
          <p className="pc-bio">{professional.bio}</p>
        ) : (
          <p className="pc-bio">Sin descripción disponible</p>
        )}
        {hasSchedule ? (
          <div className="pc-schedule-indicator">
             Horarios configurados
          </div>
        ) : (
          <div className="pc-schedule-indicator pc-schedule-indicator--inactive">
            Horarios no configurados
          </div>
        )}
        <div className="pc-actions">
          <Link to={`/professionals/${professional.id}`} className="pc-link">
            <Button variant="primary" style={{ width: '100%' }}>
              Ver Perfil
            </Button>
          </Link>
        </div>
      </Card>
    </div>
  );
};

export default ProfessionalCard;
