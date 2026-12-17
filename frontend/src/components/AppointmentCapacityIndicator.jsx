import React from 'react';
import './AppointmentCapacityIndicator.css';

export const AppointmentCapacityIndicator = ({ 
  currentParticipants = 0, 
  maxCapacity = 1,
  status = 'AVAILABLE',
  isGroupAppointment = false,
  size = 'medium' // 'small', 'medium', 'large'
}) => {
  // Solo mostrar si es appointment grupal
  if (!isGroupAppointment || maxCapacity <= 1) {
    return null;
  }

  const availableSpots = maxCapacity - currentParticipants;
  const occupancyPercentage = (currentParticipants / maxCapacity) * 100;

  const getStatusColor = () => {
    if (status === 'CONFIRMED' || status === 'CANCELLED') {
      return 'gray';
    }
    
    if (occupancyPercentage >= 100) {
      return 'full';
    } else if (occupancyPercentage >= 80) {
      return 'almost-full';
    } else if (occupancyPercentage >= 50) {
      return 'half';
    } else if (currentParticipants > 0) {
      return 'available';
    }
    return 'empty';
  };

  const getStatusText = () => {
    if (status === 'CONFIRMED') {
      return 'Confirmado';
    }
    if (status === 'CANCELLED') {
      return 'Cancelado';
    }
    if (availableSpots === 0) {
      return 'Completo';
    }
    if (availableSpots === 1) {
      return '1 lugar disponible';
    }
    return `${availableSpots} lugares disponibles`;
  };

  const statusColor = getStatusColor();
  const statusText = getStatusText();

  return (
    <div className={`capacity-indicator capacity-${size}`}>
      <div className="capacity-header">
        <span className="capacity-icon"></span>
        <span className="capacity-count">
          {currentParticipants} / {maxCapacity}
        </span>
      </div>

      <div className="capacity-progress">
        <div 
          className={`progress-fill ${statusColor}`}
          style={{ width: `${Math.min(occupancyPercentage, 100)}%` }}
        >
          {occupancyPercentage >= 30 && (
            <span className="progress-label">
              {Math.round(occupancyPercentage)}%
            </span>
          )}
        </div>
      </div>

      <div className={`capacity-status ${statusColor}`}>
        {statusText}
      </div>
    </div>
  );
};

export default AppointmentCapacityIndicator;

