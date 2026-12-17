import React from 'react';
import { Building2, User, MapPin, Star, Users } from 'lucide-react';
import Button from '../ui/Button';

/**
 * Tarjeta universal que se adapta a sucursales, profesionales y empresas.
 * Todos tienen el mismo CTA: "Sacar Turno"
 */
const UniversalCard = ({ result, onBookClick }) => {
  if (!result) return null;

  const { type, name, subtitle, address, rating, reviewCount, tags, distance, 
          availability, professionalsCount, branchesCount, imageUrl } = result;

  // Iconos según tipo
  const getIcon = () => {
    switch (type) {
      case 'BRANCH':
        return <Building2 className="vinda-icon" size={28} />;
      case 'PROFESSIONAL':
        return <User className="vinda-icon" size={28} />;
      case 'COMPANY':
        return '';
      default:
        return <MapPin className="vinda-icon" size={28} />;
    }
  };

  // Badge de disponibilidad
  const getAvailabilityBadge = () => {
    if (!availability || availability === 'UNKNOWN') return null;
    
    const badges = {
      TODAY: { text: 'Disponible hoy', color: '#16a34a' },
      THIS_WEEK: { text: 'Esta semana', color: '#0f3a5a' },
      LATER: { text: 'Próximamente', color: '#737373' },
    };
    
    const badge = badges[availability];
    if (!badge) return null;
    
    return (
      <span style={{
        padding: '0.25rem 0.5rem',
        fontSize: '0.75rem',
        fontWeight: '500',
        color: '#ffffff',
        backgroundColor: badge.color,
        borderRadius: '4px',
        textTransform: 'uppercase',
        letterSpacing: '0.5px',
      }}>
        {badge.text}
      </span>
    );
  };

  const cardStyle = {
    border: '1px solid #e5e5e5',
    borderRadius: '8px',
    padding: '1.5rem',
    backgroundColor: '#ffffff',
    transition: 'all 0.2s',
    cursor: 'pointer',
    height: '100%',
    display: 'flex',
    flexDirection: 'column',
  };

  const headerStyle = {
    display: 'flex',
    alignItems: 'flex-start',
    gap: '1rem',
    marginBottom: '1rem',
  };

  const iconStyle = {
    fontSize: '2rem',
    flexShrink: 0,
  };

  const contentStyle = {
    flex: 1,
    minWidth: 0,
  };

  const titleStyle = {
    fontSize: '1.125rem',
    fontWeight: '600',
    color: '#000000',
    marginBottom: '0.25rem',
    overflow: 'hidden',
    textOverflow: 'ellipsis',
    whiteSpace: 'nowrap',
  };

  const subtitleStyle = {
    fontSize: '0.875rem',
    color: '#737373',
    marginBottom: '0.5rem',
  };

  const infoRowStyle = {
    display: 'flex',
    alignItems: 'center',
    gap: '1rem',
    fontSize: '0.875rem',
    color: '#525252',
    marginBottom: '0.75rem',
    flexWrap: 'wrap',
  };

  const tagsStyle = {
    display: 'flex',
    gap: '0.5rem',
    flexWrap: 'wrap',
    marginBottom: '1rem',
  };

  const tagStyle = {
    padding: '0.25rem 0.5rem',
    fontSize: '0.75rem',
    color: '#525252',
    backgroundColor: '#f5f5f5',
    borderRadius: '4px',
  };

  const footerStyle = {
    display: 'flex',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginTop: 'auto',
    paddingTop: '1rem',
  };

  return (
    <div 
      style={cardStyle}
      data-testid={result.id != null ? `card-${(result.type || 'item').toLowerCase()}-${result.id}` : undefined}
      onMouseEnter={(e) => {
        e.currentTarget.style.borderColor = '#000000';
        e.currentTarget.style.boxShadow = '0 4px 12px rgba(0,0,0,0.1)';
      }}
      onMouseLeave={(e) => {
        e.currentTarget.style.borderColor = '#e5e5e5';
        e.currentTarget.style.boxShadow = 'none';
      }}
    >
      {/* Header con icono y título */}
      <div style={headerStyle}>
        <span style={iconStyle}>{getIcon()}</span>
        <div style={contentStyle}>
          <h3 style={titleStyle}>{name}</h3>
          {subtitle && <p style={subtitleStyle}>{subtitle}</p>}
        </div>
      </div>

      {/* Dirección (solo sucursales) */}
      {address && (
        <div style={{ fontSize: '0.875rem', color: '#525252', marginBottom: '0.75rem' }}>
          <MapPin className="vinda-icon" size={14} /> {address}
        </div>
      )}

      {/* Info Row: Rating, Reviews, Distance */}
      <div style={infoRowStyle}>
        {rating && (
          <span>
            <Star className="vinda-icon" size={14} /> {rating.toFixed(1)} {reviewCount > 0 && `(${reviewCount})`}
          </span>
        )}
        
        {distance && (
          <span> {distance.toFixed(1)} km</span>
        )}
        
        {professionalsCount > 0 && (
          <span><Users className="vinda-icon" size={14} /> {professionalsCount} {professionalsCount === 1 ? 'profesional' : 'profesionales'}</span>
        )}
        
        {branchesCount > 0 && (
          <span><Building2 className="vinda-icon" size={14} /> {branchesCount} {branchesCount === 1 ? 'sucursal' : 'sucursales'}</span>
        )}
      </div>

      {/* Tags */}
      {tags && tags.length > 0 && (
        <div style={tagsStyle}>
          {tags.slice(0, 5).map((tag, index) => (
            <span key={index} style={tagStyle}>
              {tag}
            </span>
          ))}
        </div>
      )}

      {/* Footer: Availability + CTA */}
      <div style={footerStyle}>
        <div>
          {getAvailabilityBadge()}
        </div>
        <Button 
          onClick={(e) => {
            e.stopPropagation();
            onBookClick(result);
          }}
          size="small"
        >
          Sacar Turno →
        </Button>
      </div>
    </div>
  );
};

export default UniversalCard;

