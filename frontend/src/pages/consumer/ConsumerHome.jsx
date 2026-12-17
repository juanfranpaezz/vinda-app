import React from 'react';
import { Link } from 'react-router-dom';
import { Building2, ArrowRight, CheckCircle } from 'lucide-react';
import Card from '../../components/ui/Card';
import './ConsumerHome.css';

const ConsumerHome = () => {
  return (
    <div className="consumer-home-page">
      <div className="consumer-home-container">
        <Card className="consumer-home-card">
          <div className="consumer-home-header">
            <CheckCircle size={64} className="consumer-home-icon" />
            <h1 className="consumer-home-title">¡Bienvenido a VINDA!</h1>
            <p className="consumer-home-subtitle">
              Tu cuenta de cliente fue creada exitosamente
            </p>
          </div>

          <div className="consumer-home-content">
            <p className="consumer-home-text">
              Ahora podés gestionar tus turnos y permisos con los negocios donde te atendés.
            </p>

            <Link to="/consumer/businesses" className="consumer-home-link">
              <Card className="consumer-home-action-card">
                <Building2 size={32} className="action-icon" />
                <div className="action-content">
                  <h3 className="action-title">Mis negocios vinculados</h3>
                  <p className="action-description">
                    Ver y gestionar permisos de tus negocios
                  </p>
                </div>
                <ArrowRight size={24} className="action-arrow" />
              </Card>
            </Link>
          </div>
        </Card>
      </div>
    </div>
  );
};

export default ConsumerHome;
