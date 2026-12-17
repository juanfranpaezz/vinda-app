import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import QRCode from 'qrcode';
import Card from '../../components/ui/Card';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { getMyMembership } from '../../services/api/membershipAPI';
import { formatDate } from '../../utils/dateUtils';
import './ClientMembershipDetailPage.css';

const StatusBadge = ({ status, endDate }) => {
  const today = new Date();
  const end = endDate ? new Date(endDate) : null;
  const isExpiredByDate = end && end < today;

  let label, className;

  if (status === 'ACTIVE' && isExpiredByDate) {
    label = 'Vencida';
    className = 'cm-detail-badge expired';
  } else if (status === 'ACTIVE') {
    label = 'Activa';
    className = 'cm-detail-badge active';
  } else if (status === 'SUSPENDED') {
    label = 'Suspendida';
    className = 'cm-detail-badge suspended';
  } else {
    label = 'Vencida';
    className = 'cm-detail-badge expired';
  }

  return <span className={className}>{label}</span>;
};

const ClientMembershipDetailPage = () => {
  const { membershipId } = useParams();
  const navigate = useNavigate();
  const [membership, setMembership] = useState(null);
  const [loading, setLoading] = useState(true);
  const [qrDataUrl, setQrDataUrl] = useState(null);
  const [qrError, setQrError] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await getMyMembership(membershipId);
      setMembership(data);
    } catch {
      showToast('No se pudo cargar la membresía', 'error');
      navigate('/client/memberships');
    } finally {
      setLoading(false);
    }
  }, [membershipId, navigate]);

  useEffect(() => { load(); }, [load]);

  // Generar QR cuando tengamos el qrCode
  useEffect(() => {
    if (!membership?.qrCode) return;

    QRCode.toDataURL(membership.qrCode, {
      width: 280,
      margin: 2,
      color: {
        dark: '#1a1a1a',
        light: '#ffffff',
      },
      errorCorrectionLevel: 'M',
    })
      .then((url) => setQrDataUrl(url))
      .catch(() => setQrError(true));
  }, [membership?.qrCode]);

  if (loading) {
    return (
      <div className="cm-detail-page">
        <div className="page-loading"><LoadingSpinner /></div>
      </div>
    );
  }

  if (!membership) return null;

  const today = new Date();
  const end = membership.endDate ? new Date(membership.endDate) : null;
  const isValid = membership.status === 'ACTIVE' && end && end >= today;

  return (
    <div className="cm-detail-page">
      <button className="cm-back-btn" onClick={() => navigate('/client/memberships')}>
        ← Volver
      </button>

      {/* Membership card visual */}
      <div className={`cm-membership-card ${isValid ? 'valid' : 'invalid'}`}>
        <div className="cm-card-brand">
          <span className="cm-card-icon"></span>
          <span className="cm-card-label">MEMBRESÍA</span>
        </div>

        <div className="cm-card-body">
          <div className="cm-card-company">{membership.companyName}</div>
          <div className="cm-card-plan">{membership.planName}</div>
          {membership.planDescription && (
            <div className="cm-card-plan-desc">{membership.planDescription}</div>
          )}
        </div>

        <div className="cm-card-info-row">
          <div className="cm-card-info-item">
            <span className="cm-info-label">Desde</span>
            <span className="cm-info-value">{membership.startDate ? formatDate(membership.startDate) : '—'}</span>
          </div>
          <div className="cm-card-info-item">
            <span className="cm-info-label">Hasta</span>
            <span className="cm-info-value">{membership.endDate ? formatDate(membership.endDate) : '—'}</span>
          </div>
          <div className="cm-card-info-item">
            <span className="cm-info-label">Estado</span>
            <StatusBadge status={membership.status} endDate={membership.endDate} />
          </div>
        </div>
      </div>

      {/* QR section */}
      <Card className="cm-qr-card">
        <h2 className="cm-qr-title">Tu código QR</h2>
        <p className="cm-qr-subtitle">
          Mostrá este QR en el estudio para que validen tu membresía.
        </p>

        {!isValid && (
          <div className="cm-qr-invalid-warning">
            Esta membresía no está activa — el QR no será válido en el estudio.
          </div>
        )}

        <div className="cm-qr-wrapper">
          {qrError ? (
            <div className="cm-qr-error">
              No se pudo generar el QR. Mostrá este código al staff:
              <code className="cm-qr-code-text">{membership.qrCode}</code>
            </div>
          ) : qrDataUrl ? (
            <img
              src={qrDataUrl}
              alt="QR de membresía"
              className={`cm-qr-image ${!isValid ? 'grayscale' : ''}`}
            />
          ) : (
            <div className="cm-qr-loading"><LoadingSpinner /></div>
          )}
        </div>

        <p className="cm-qr-footer">
          El QR es estático y funciona sin conexión.
        </p>
      </Card>

      {membership.notes && (
        <Card className="cm-notes-card">
          <h3>Notas</h3>
          <p>{membership.notes}</p>
        </Card>
      )}
    </div>
  );
};

export default ClientMembershipDetailPage;
