import React, { useState, useEffect } from 'react';
import { getServices, getPriceDisplay } from '../../services/api/serviceAPI';
import { Card } from '../ui/Card';
import { LoadingSpinnerBlock } from './ui/LoadingSpinner';
import logger from '../utils/logger';
import './ServiceSelector.css';

export const ServiceSelector = ({ onServiceSelect, selectedServiceId = null, professionalId = null }) => {
  const [services, setServices] = useState([]);
  const [loading, setLoading] = useState(true);
  const [selectedService, setSelectedService] = useState(null);

  useEffect(() => {
    loadServices();
  }, [professionalId]);

  useEffect(() => {
    if (selectedServiceId && services.length > 0) {
      const service = services.find(s => s.id === selectedServiceId);
      setSelectedService(service);
    }
  }, [selectedServiceId, services]);

  const loadServices = async () => {
    try {
      setLoading(true);
      // Si no se pasa profesional, obtener todos los servicios activos de la empresa
      const data = await getServices();
      setServices(data);
    } catch (error) {
      logger.error('Error loading services', error);
      setServices([]);
    } finally {
      setLoading(false);
    }
  };

  const handleSelectService = (service) => {
    setSelectedService(service);
    if (onServiceSelect) {
      onServiceSelect(service);
    }
  };

  const formatDuration = (minutes) => {
    if (minutes < 60) {
      return `${minutes} min`;
    }
    const hours = Math.floor(minutes / 60);
    const mins = minutes % 60;
    return mins > 0 ? `${hours}h ${mins}min` : `${hours}h`;
  };

  // formatPrice(price) eliminada — reemplazada por getPriceDisplay(service.prices) del serviceAPI
  // que respeta el Voto P2=A CEO: ARS > USD > "Precio a consultar" (campo service.price eliminado Bloque A backend)

  if (loading) {
    return <div className="service-selector-loading"><LoadingSpinnerBlock minHeight="160px" /></div>;
  }

  if (services.length === 0) {
    return (
      <div className="no-services">
        <p>No hay servicios disponibles</p>
      </div>
    );
  }

  return (
    <div className="service-selector">
      <h3 className="selector-title">Seleccioná un servicio</h3>
      <div className="services-list">
        {services.map(service => (
          <Card
            key={service.id}
            className={`service-option ${selectedService?.id === service.id ? 'selected' : ''}`}
            onClick={() => handleSelectService(service)}
          >
            <div className="service-content">
              <div className="service-main">
                <h4 className="service-name">{service.name}</h4>
                {service.description && (
                  <p className="service-description">{service.description}</p>
                )}
              </div>

              <div className="service-details-grid">
                <div className="service-detail">
                  <span className="detail-icon"></span>
                  <span className="detail-text">{formatDuration(service.durationMinutes)}</span>
                </div>

                {service.maxCapacity > 1 && (
                  <div className="service-detail">
                    <span className="detail-icon"></span>
                    <span className="detail-text">
                      {service.maxCapacity === 1 ? 'Individual' : `Hasta ${service.maxCapacity} personas`}
                    </span>
                  </div>
                )}

                <div className="service-detail">
                  <span className="detail-icon"></span>
                  <span className="detail-text price">{getPriceDisplay(service.prices)}</span>
                </div>
              </div>

              {selectedService?.id === service.id && (
                <div className="selected-indicator">
                  <span className="checkmark"></span>
                  Seleccionado
                </div>
              )}
            </div>
          </Card>
        ))}
      </div>

      {selectedService && (
        <div className="selected-service-summary">
          <div className="summary-content">
            <strong>{selectedService.name}</strong>
            <span className="summary-duration">
              {formatDuration(selectedService.durationMinutes)}
              {selectedService.breakAfterMinutes > 0 && 
                ` + ${selectedService.breakAfterMinutes} min descanso`
              }
            </span>
          </div>
          <span className="summary-price">{formatPrice(selectedService.price)}</span>
        </div>
      )}
    </div>
  );
};

export default ServiceSelector;

