import React, { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { ArrowLeft, Building2, Users, AlertCircle } from 'lucide-react';
import { getConsumerLinks } from '../../api/consumerLinksAPI';
import { showToast } from '../../utils/showToast';
import Card from '../../components/ui/Card';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import './MyBusinesses.css';

const MyBusinesses = () => {
  const [links, setLinks] = useState([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    loadLinks();
  }, []);

  const loadLinks = async () => {
    setLoading(true);
    try {
      const data = await getConsumerLinks();
      setLinks(data || []);
    } catch (err) {
      showToast(err.message || 'No se pudieron cargar tus negocios vinculados', 'error');
    } finally {
      setLoading(false);
    }
  };

  if (loading) {
    return (
      <div className="mb-page">
        <LoadingSpinner />
      </div>
    );
  }

  return (
    <div className="mb-page">
      <Link to="/client/profile" className="mb-back-link">
        <ArrowLeft size={16} /> Volver al perfil
      </Link>

      <h1 className="mb-title">Mis negocios vinculados</h1>
      <p className="mb-subtitle">
        Gestioná los permisos de cada negocio con el que te atendés
      </p>

      {links.length === 0 ? (
        <Card className="mb-empty-state">
          <Building2 size={48} className="mb-empty-icon" />
          <h3 className="mb-empty-title">No tenés negocios vinculados</h3>
          <p className="mb-empty-text">
            Cuando reserves un turno o te atiendas en un negocio, aparecerá acá
          </p>
        </Card>
      ) : (
        <div className="mb-grid">
          {links.map((link) => (
            <Link
              key={link.id}
              to={`/consumer/permissions/${link.companyUsername}`}
              className="mb-card-link"
            >
              <Card className={`mb-business-card ${link.isBlocked ? 'mb-business-card--blocked' : ''}`}>
                <div className="mb-business-header">
                  {link.companyLogoUrl ? (
                    <img
                      src={link.companyLogoUrl}
                      alt={link.companyName}
                      className="mb-business-logo"
                    />
                  ) : (
                    <div className="mb-business-logo-placeholder">
                      <Building2 size={24} />
                    </div>
                  )}
                  <div className="mb-business-info">
                    <h3 className="mb-business-name">{link.companyName}</h3>
                    <p className="mb-business-username">@{link.companyUsername}</p>
                  </div>
                </div>

                <div className="mb-business-stats">
                  <div className="mb-stat">
                    <Users size={16} />
                    <span>{link.visitCount || 0} visitas</span>
                  </div>
                  {link.lastVisitAt && (
                    <p className="mb-last-visit">
                      Última visita: {new Date(link.lastVisitAt).toLocaleDateString('es-AR')}
                    </p>
                  )}
                </div>

                {link.isBlocked && (
                  <div className="mb-blocked-notice">
                    <AlertCircle size={16} />
                    <span>Vinculación revocada</span>
                  </div>
                )}

                {!link.isBlocked && (
                  <div className="mb-permissions-summary">
                    {link.allowDirectBooking && <span className="mb-perm-badge">Reserva directa</span>}
                    {link.allowAiPropose && <span className="mb-perm-badge">Propuestas IA</span>}
                    {link.allowCancel && <span className="mb-perm-badge">Cancelar</span>}
                  </div>
                )}
              </Card>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
};

export default MyBusinesses;
