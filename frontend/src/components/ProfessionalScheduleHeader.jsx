import React from 'react';
import Button from './ui/Button';

const ProfessionalScheduleHeader = ({ 
  scheduleFilter = 'all', // 'all' | 'available' | 'booked'
  onFilterChange
}) => {
  const headerStyle = {
    display: 'flex',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: '2rem',
    flexWrap: 'wrap',
    gap: '1rem',
  };

  const titleStyle = {
    fontSize: '1.75rem',
    fontWeight: '700',
    color: '#000000',
    textTransform: 'uppercase',
    letterSpacing: '1px',
  };

  const actionsStyle = {
    display: 'flex',
    gap: '0.75rem',
    flexWrap: 'wrap',
    alignItems: 'center',
  };

  const filterLabelStyle = {
    fontSize: '0.875rem',
    fontWeight: '500',
    color: '#666',
    marginRight: '0.5rem',
  };

  return (
    <div style={headerStyle}>
      <h1 style={titleStyle}>Mis Horarios</h1>
      <div style={actionsStyle}>
        <span style={filterLabelStyle}>Mostrar:</span>
        <Button
          variant={scheduleFilter === 'available' ? 'primary' : 'secondary'}
          onClick={() => onFilterChange('available')}
        >
          Disponibles
        </Button>
        <Button
          variant={scheduleFilter === 'booked' ? 'primary' : 'secondary'}
          onClick={() => onFilterChange('booked')}
        >
          Con Reservas
        </Button>
        <Button
          variant={scheduleFilter === 'all' ? 'primary' : 'secondary'}
          onClick={() => onFilterChange('all')}
        >
          Todos
        </Button>
      </div>
    </div>
  );
};

export default ProfessionalScheduleHeader;

