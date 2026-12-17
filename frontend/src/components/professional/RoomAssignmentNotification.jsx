import React, { useState } from 'react';
import { professionalAPI } from '../../services/api/professionalAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './RoomAssignmentNotification.css';

/**
 * Componente para mostrar notificaciones de asignación a sala.
 * Aparece cuando el owner asigna al profesional a una sala.
 * 
 * Props:
 * - notification: Objeto con la notificación
 * - onAction: Callback cuando se acepta/rechaza
 */
const RoomAssignmentNotification = ({ notification, onAction }) => {
  const [loading, setLoading] = useState(false);
  const [showRejectModal, setShowRejectModal] = useState(false);
  const [rejectReason, setRejectReason] = useState('');

  const data = notification.data ? JSON.parse(notification.data) : {};

  const handleAccept = async () => {
    try {
      setLoading(true);
      await professionalAPI.acceptRoomAssignment(data.assignmentId);
      
      showToast('Asignación aceptada. Los horarios se agregaron a tu calendario.', 'success');
      
      if (onAction) {
        onAction('accepted');
      }
    } catch (error) {
      logger.error('Error accepting assignment', error);
      showToast('Error al aceptar la asignación', 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleReject = async () => {
    if (!rejectReason.trim()) {
      showToast('Por favor indica el motivo del rechazo', 'error');
      return;
    }

    try {
      setLoading(true);
      await professionalAPI.rejectRoomAssignment(data.assignmentId, {
        reason: rejectReason
      });
      
      showToast('Asignación rechazada', 'success');
      setShowRejectModal(false);
      
      if (onAction) {
        onAction('rejected');
      }
    } catch (error) {
      logger.error('Error rejecting assignment', error);
      showToast('Error al rechazar la asignación', 'error');
    } finally {
      setLoading(false);
    }
  };

  const getScheduleDetails = () => {
    const details = [];
    
    if (data.weekdayName) {
      details.push(data.weekdayName);
    } else {
      details.push('Todos los días');
    }
    
    if (data.startTime && data.endTime) {
      details.push(`${data.startTime} - ${data.endTime}`);
    } else {
      details.push('Todo el horario de la sala');
    }
    
    return details.join(', ');
  };

  return (
    <div className="room-assignment-notification">
      <div className="notification-header">
        <span className="notification-icon"></span>
        <h3>{notification.title || 'Nueva asignación'}</h3>
      </div>

      <div className="notification-body">
        <p className="notification-message">{notification.message}</p>
        
        <div className="assignment-details">
          <div className="detail-item">
            <span className="detail-label">Sala:</span>
            <span className="detail-value">{data.roomName}</span>
          </div>
          <div className="detail-item">
            <span className="detail-label">Sucursal:</span>
            <span className="detail-value">{data.branchName}</span>
          </div>
          <div className="detail-item">
            <span className="detail-label">Empresa:</span>
            <span className="detail-value">{data.companyName}</span>
          </div>
          <div className="detail-item">
            <span className="detail-label">Horarios:</span>
            <span className="detail-value">{getScheduleDetails()}</span>
          </div>
          <div className="detail-item">
            <span className="detail-label">Asignado por:</span>
            <span className="detail-value">{data.assignedByName}</span>
          </div>
        </div>

        {notification.actionRequired && !showRejectModal && (
          <div className="notification-actions">
            <button
              className="btn btn-accept"
              onClick={handleAccept}
              disabled={loading}
            >
              {loading ? 'Aceptando...' : ' Aceptar asignación'}
            </button>
            <button
              className="btn btn-reject"
              onClick={() => setShowRejectModal(true)}
              disabled={loading}
            >
               Rechazar
            </button>
          </div>
        )}

        {showRejectModal && (
          <div className="reject-modal">
            <h4>Motivo del rechazo</h4>
            <textarea
              className="reject-reason"
              value={rejectReason}
              onChange={(e) => setRejectReason(e.target.value)}
              placeholder="Explicá por qué no podés aceptar esta asignación..."
              rows="4"
              autoFocus
            />
            <div className="modal-actions">
              <button
                className="btn btn-secondary"
                onClick={() => setShowRejectModal(false)}
                disabled={loading}
              >
                Cancelar
              </button>
              <button
                className="btn btn-danger"
                onClick={handleReject}
                disabled={loading || !rejectReason.trim()}
              >
                {loading ? 'Rechazando...' : 'Confirmar rechazo'}
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

export default RoomAssignmentNotification;

