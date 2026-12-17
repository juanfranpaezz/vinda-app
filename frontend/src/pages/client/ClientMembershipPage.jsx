import React, { useState, useEffect, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import Card from '../../components/ui/Card';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { getMyMemberships } from '../../services/api/membershipAPI';
import { formatDate } from '../../utils/dateUtils';
import './ClientMembershipPage.css';

const StatusBadge = ({ status, endDate }) => {
  const today = new Date();
  const end = endDate ? new Date(endDate) : null;
  const isExpiredByDate = end && end < today;

  let label = status;
  let className = 'cm-badge';

  if (status === 'ACTIVE' && isExpiredByDate) {
    label = 'Vencida';
    className += ' expired';
  } else if (status === 'ACTIVE') {
    label = 'Activa';
    className += ' active';
  } else if (status === 'SUSPENDED') {
    label = 'Suspendida';
    className += ' suspended';
  } else if (status === 'EXPIRED') {
    label = 'Vencida';
    className += ' expired';
  }

  return <span className={className}>{label}</span>;
};

const ClientMembershipPage = () => {
  const [memberships, setMemberships] = useState([]);
  const [loading, setLoading] = useState(true);
  const navigate = useNavigate();

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await getMyMemberships();
      setMemberships(Array.isArray(data) ? data : []);
    } catch {
      showToast('Error al cargar tus membresías', 'error');
      setMemberships([]);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  if (loading) {
    return (
      <div className="client-membership-page">
        <div className="page-loading"><LoadingSpinner /></div>
      </div>
    );
  }

  return (
    <div className="client-membership-page">
      <div className="page-header">
        <h1>Mis membresías</h1>
        <p className="subtitle">
          Mostrá tu QR en el estudio para validar tu membresía.
        </p>
      </div>

      {memberships.length === 0 ? (
        <Card className="cm-empty-card">
          <div className="cm-empty">
            <span className="cm-empty-icon"></span>
            <p>No tenés membresías activas.</p>
            <p className="cm-empty-hint">
              Cuando el estudio te active una membresía, aparecerá acá.
            </p>
          </div>
        </Card>
      ) : (
        <div className="cm-list">
          {memberships.map((m) => (
            <Card
              key={m.id}
              className="cm-card"
              onClick={() => navigate(`/client/memberships/${m.id}`)}
              style={{ cursor: 'pointer' }}
            >
              <div className="cm-card-header">
                <div className="cm-card-title">
                  <h3>{m.planName || 'Membresía'}</h3>
                  <StatusBadge status={m.status} endDate={m.endDate} />
                </div>
                <p className="cm-company-name">{m.companyName}</p>
              </div>

              {m.planDescription && (
                <p className="cm-plan-desc">{m.planDescription}</p>
              )}

              <div className="cm-dates">
                <span>Desde: {m.startDate ? formatDate(m.startDate) : '—'}</span>
                <span>Hasta: {m.endDate ? formatDate(m.endDate) : '—'}</span>
              </div>

              <div className="cm-card-footer">
                <span className="cm-qr-hint">Tocá para ver tu QR</span>
                <span className="cm-arrow">›</span>
              </div>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
};

export default ClientMembershipPage;
