import React, { useState, useEffect } from 'react';
import { ownerAPI } from '../../services/api/ownerAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './OwnerChangeRequestsPanel.css';

/**
 * Panel para que el owner vea y gestione solicitudes de cambio de asignaciones.
 * 
 * Props:
 * - companyId: ID de la empresa
 */
const OwnerChangeRequestsPanel = ({ companyId }) => {
  const [requests, setRequests] = useState([]);
  const [loading, setLoading] = useState(true);
  const [selectedRequest, setSelectedRequest] = useState(null);
  const [responseReason, setResponseReason] = useState('');
  const [processing, setProcessing] = useState(false);

  const weekdayNames = ['Domingo', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado'];

  useEffect(() => {
    loadRequests();
  }, [companyId]);

  const loadRequests = async () => {
    try {
      setLoading(true);
      const data = await ownerAPI.getChangeRequests(companyId, 'PENDING');
      setRequests(data);
    } catch (error) {
      logger.error('Error loading change requests', error);
      showToast('Error al cargar solicitudes', 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleApprove = async (requestId) => {
    try {
      setProcessing(true);
      await ownerAPI.approveChangeRequest(requestId, { responseReason });
      
      showToast('Solicitud aprobada y cambio aplicado', 'success');
      setSelectedRequest(null);
      setResponseReason('');
      loadRequests();
    } catch (error) {
      logger.error('Error approving request', error);
      showToast('Error al aprobar solicitud', 'error');
    } finally {
      setProcessing(false);
    }
  };

  const handleReject = async (requestId) => {
    if (!responseReason.trim()) {
      showToast('Por favor indica el motivo del rechazo', 'error');
      return;
    }

    try {
      setProcessing(false);
      await ownerAPI.rejectChangeRequest(requestId, { responseReason });
      
      showToast('Solicitud rechazada', 'success');
      setSelectedRequest(null);
      setResponseReason('');
      loadRequests();
    } catch (error) {
      logger.error('Error rejecting request', error);
      showToast('Error al rechazar solicitud', 'error');
    } finally {
      setProcessing(false);
    }
  };

  const getChangeTypeLabel = (type) => {
    switch (type) {
      case 'CANCEL': return ' Cancelar asignación';
      case 'MODIFY_TIME': return ' Modificar horarios';
      case 'REMOVE_DAY': return ' Remover día';
      default: return type;
    }
  };

  const formatDate = (dateString) => {
    return new Date(dateString).toLocaleDateString('es-AR', {
      day: '2-digit',
      month: 'short',
      hour: '2-digit',
      minute: '2-digit'
    });
  };

  if (loading) {
    return (
      <div className="change-requests-panel">
        <h3>Solicitudes de cambio</h3>
        <div className="loading"><LoadingSpinnerBlock minHeight="200px" /></div>
      </div>
    );
  }

  if (requests.length === 0) {
    return (
      <div className="change-requests-panel">
        <h3>Solicitudes de cambio</h3>
        <div className="empty-state">
          <p> No hay solicitudes pendientes</p>
        </div>
      </div>
    );
  }

  return (
    <div className="change-requests-panel">
      <div className="panel-header">
        <h3>Solicitudes de cambio</h3>
        <span className="badge">{requests.length} pendientes</span>
      </div>

      <div className="requests-list">
        {requests.map((request) => (
          <div 
            key={request.id} 
            className={`request-card ${selectedRequest?.id === request.id ? 'selected' : ''}`}
          >
            <div className="request-header">
              <div className="professional-info">
                <strong>{request.professionalName}</strong>
                <span className="email">{request.professionalEmail}</span>
              </div>
              <span className="change-type-badge">
                {getChangeTypeLabel(request.changeType)}
              </span>
            </div>

            <div className="request-details">
              <div className="detail-row">
                <span className="label">Sala:</span>
                <span>{request.roomName} - {request.branchName}</span>
              </div>
              
              {request.changeType === 'MODIFY_TIME' && (
                <div className="detail-row proposed-time">
                  <span className="label">Horario propuesto:</span>
                  <span>
                    {weekdayNames[request.proposedWeekday]} {request.proposedStartTime} - {request.proposedEndTime}
                  </span>
                </div>
              )}

              {request.changeType === 'REMOVE_DAY' && (
                <div className="detail-row">
                  <span className="label">Día a remover:</span>
                  <span>{weekdayNames[request.proposedWeekday]}</span>
                </div>
              )}

              <div className="reason-box">
                <span className="label">Motivo:</span>
                <p>{request.requestReason}</p>
              </div>

              <div className="request-meta">
                <span className="date">Solicitado: {formatDate(request.createdAt)}</span>
              </div>
            </div>

            {selectedRequest?.id === request.id ? (
              <div className="response-form">
                <textarea
                  className="response-input"
                  placeholder="Razón de tu decisión (opcional para aprobar, recomendado para rechazar)..."
                  value={responseReason}
                  onChange={(e) => setResponseReason(e.target.value)}
                  rows="3"
                />
                <div className="response-actions">
                  <button
                    className="btn btn-cancel"
                    onClick={() => {
                      setSelectedRequest(null);
                      setResponseReason('');
                    }}
                    disabled={processing}
                  >
                    Cancelar
                  </button>
                  <button
                    className="btn btn-reject"
                    onClick={() => handleReject(request.id)}
                    disabled={processing}
                  >
                    {processing ? 'Procesando...' : 'Rechazar'}
                  </button>
                  <button
                    className="btn btn-approve"
                    onClick={() => handleApprove(request.id)}
                    disabled={processing}
                  >
                    {processing ? 'Procesando...' : ' Aprobar'}
                  </button>
                </div>
              </div>
            ) : (
              <div className="request-actions">
                <button
                  className="btn btn-review"
                  onClick={() => setSelectedRequest(request)}
                >
                  Revisar solicitud
                </button>
              </div>
            )}
          </div>
        ))}
      </div>
    </div>
  );
};

export default OwnerChangeRequestsPanel;

