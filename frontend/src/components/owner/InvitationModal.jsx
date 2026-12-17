import React, { useState } from 'react';
import { AlertTriangle, Users } from 'lucide-react';
import * as notificationAPI from '../../services/api/notificationAPI';
import { showConfirm } from '../../utils/showConfirm';
import './InvitationModal.css';

/**
 * Modal para aceptar/rechazar invitación profesional.
 * 
 * Usado cuando el usuario hace clic en una notificación de invitación.
 * 
 * Muestra:
 * - Nombre de la empresa
 * - Nombre del owner que invita
 * - Mensaje personalizado (si existe)
 * - Fecha de invitación y expiración
 * - Botones: Aceptar, Rechazar, Cancelar
 */
const InvitationModal = ({ isOpen, onClose, invitation, onAccept, onReject }) => {
  const [isProcessing, setIsProcessing] = useState(false);
  const [error, setError] = useState(null);

  /**
   * Maneja aceptar invitación.
   */
  const handleAccept = async () => {
    setIsProcessing(true);
    setError(null);

    try {
      await notificationAPI.acceptInvitation(invitation.id);
      onAccept(invitation);
      onClose();
      
      // Recargar página para actualizar roles
      setTimeout(() => {
        window.location.reload();
      }, 500);
    } catch (err) {
      const errorMessage = err.response?.data?.message || 'Error al aceptar la invitación';
      setError(errorMessage);
    } finally {
      setIsProcessing(false);
    }
  };

  /**
   * Maneja rechazar invitación.
   */
  const handleReject = async () => {
    if (!await showConfirm('¿Estás seguro de que quieres rechazar esta invitación?', { title: 'Rechazar invitación', confirmText: 'Rechazar', danger: true })) {
      return;
    }

    setIsProcessing(true);
    setError(null);

    try {
      await notificationAPI.rejectInvitation(invitation.id);
      onReject(invitation);
      onClose();
    } catch (err) {
      const errorMessage = err.response?.data?.message || 'Error al rechazar la invitación';
      setError(errorMessage);
    } finally {
      setIsProcessing(false);
    }
  };

  /**
   * Formatea fecha.
   */
  const formatDate = (dateString) => {
    const date = new Date(dateString);
    return date.toLocaleDateString('es-AR', {
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    });
  };

  /**
   * Calcula días restantes.
   */
  const getDaysRemaining = () => {
    if (!invitation || !invitation.data) return null;
    
    const expiresAt = invitation.expiresAt || invitation.data.expiresAt;
    if (!expiresAt) return null;

    const now = new Date();
    const expiry = new Date(expiresAt);
    const diffTime = expiry - now;
    const diffDays = Math.ceil(diffTime / (1000 * 60 * 60 * 24));

    return diffDays;
  };

  if (!isOpen || !invitation) return null;

  const daysRemaining = getDaysRemaining();
  const isExpired = invitation.expired || daysRemaining < 0;

  // [Q3=A] Parametrizar copy según rol. El campo "role" viene en invitation.data
  // (mapa de NotificationDTO) seteado por ProfessionalInvitationStrategy.
  // Default "profesional" para retrocompatibilidad con invitaciones previas sin "role".
  // EJE 18 (V1.0 Laura — 2026-05-22): SUPERVISOR se muestra como "Coordinador/a" al invitado.
  const rolLabel = invitation.data?.role === 'SUPERVISOR' ? 'coordinador/a' : 'profesional';
  const rolTitle = invitation.data?.role === 'SUPERVISOR' ? 'Coordinador/a' : 'Profesional';

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content invitation-modal" onClick={(e) => e.stopPropagation()}>
        {/* Header */}
        <div className="modal-header">
          <h2 className="modal-title">Invitación como {rolTitle}</h2>
          <button
            className="modal-close-btn"
            onClick={onClose}
            disabled={isProcessing}
          >
            ×
          </button>
        </div>

        {/* Body */}
        <div className="modal-body">
          {error && (
            <div className="modal-error">
              {error}
            </div>
          )}

          {isExpired && (
            <div className="invitation-expired-warning">
              <AlertTriangle className="vinda-icon" size={14} /> Esta invitación ha expirado
            </div>
          )}

          {/* Información de la invitación */}
          <div className="invitation-info">
            <div className="invitation-icon"><Users className="vinda-icon" size={16} /></div>
            
            <div className="invitation-details">
              <p className="invitation-text">
                <strong>{invitation.data?.inviterName || 'Un owner'}</strong> te ha invitado a unirte como <strong>{rolLabel}</strong> a:
              </p>
              
              <h3 className="invitation-company">
                {invitation.data?.companyName || 'la empresa'}
              </h3>

              {invitation.data?.message && (
                <div className="invitation-message">
                  <p className="invitation-message-label">Mensaje:</p>
                  <p className="invitation-message-text">{invitation.data.message}</p>
                </div>
              )}

              <div className="invitation-meta">
                <p>
                  <strong>Fecha de invitación:</strong>{' '}
                  {formatDate(invitation.createdAt)}
                </p>
                
                {daysRemaining !== null && !isExpired && (
                  <p>
                    <strong>Vence en:</strong>{' '}
                    <span className={daysRemaining <= 2 ? 'text-warning' : ''}>
                      {daysRemaining} {daysRemaining === 1 ? 'día' : 'días'}
                    </span>
                  </p>
                )}
              </div>
            </div>
          </div>

          {/* Footer con botones */}
          <div className="modal-footer">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={onClose}
              disabled={isProcessing}
            >
              Cancelar
            </button>
            
            {!isExpired && (
              <>
                <button
                  type="button"
                  className="btn btn-danger"
                  onClick={handleReject}
                  disabled={isProcessing}
                >
                  {isProcessing ? 'Procesando...' : 'Rechazar'}
                </button>
                
                <button
                  type="button"
                  className="btn btn-success"
                  onClick={handleAccept}
                  disabled={isProcessing}
                >
                  {isProcessing ? 'Aceptando...' : 'Aceptar Invitación'}
                </button>
              </>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

export default InvitationModal;
