import React, { useState, useEffect } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { AlertTriangle, Mail, Building2, Calendar, Clock, CheckCircle, ThumbsUp, Check, X } from 'lucide-react';
import { useAuth } from '../state/AuthContext';
import * as notificationAPI from '../services/api/notificationAPI';
import { showToast } from '../utils/showToast';
import { showConfirm } from '../utils/showConfirm';
import { LoadingSpinnerBlock } from '../components/ui/LoadingSpinner';
import logger from '../utils/logger';
import './InvitationsPage.css';

/**
 * Página de invitaciones pendientes.
 * 
 * Muestra todas las invitaciones para unirse como profesional a empresas.
 * El usuario puede aceptar o rechazar las invitaciones.
 * 
 * Características:
 * - Lista de invitaciones pendientes
 * - Botones para aceptar/rechazar
 * - Información de la empresa y el invitador
 * - Estado de expiración
 * - Vista de detalle cuando se accede a /invitations/:id
 */
const InvitationsPage = () => {
  const navigate = useNavigate();
  const { id } = useParams(); // Si viene de notificación, puede tener ID
  const { loadUserRoles } = useAuth(); // ← Importar loadUserRoles del contexto
  const [invitations, setInvitations] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [processingId, setProcessingId] = useState(null);
  const [schedulePermissions, setSchedulePermissions] = useState({}); // { invitationId: boolean }

  /**
   * Carga invitaciones pendientes.
   */
  useEffect(() => {
    loadInvitations();
  }, []);

  /**
   * Si hay un ID específico, hacer scroll a esa invitación.
   */
  useEffect(() => {
    if (id && invitations.length > 0) {
      const element = document.getElementById(`invitation-${id}`);
      if (element) {
        element.scrollIntoView({ behavior: 'smooth', block: 'center' });
        element.classList.add('invitation-card-highlight');
        setTimeout(() => {
          element.classList.remove('invitation-card-highlight');
        }, 2000);
      }
    }
  }, [id, invitations]);

  const loadInvitations = async () => {
    setLoading(true);
    setError(null);
    
    try {
      const data = await notificationAPI.getPendingInvitations();
      setInvitations(data || []);
    } catch (err) {
      logger.error('Error loading invitations', err);
      setError('Error al cargar las invitaciones. Por favor, intenta de nuevo.');
    } finally {
      setLoading(false);
    }
  };

  /**
   * Acepta una invitación.
   */
  const handleAccept = async (invitationId) => {
    if (processingId) return; // Prevenir doble click
    
    setProcessingId(invitationId);
    
    try {
      // Obtener preferencia de gestión de horarios (por defecto false = más seguro)
      const allowsScheduleManagement = schedulePermissions[invitationId] || false;
      
      logger.debug('[InvitationsPage] Aceptando invitación', { invitationId, allowsScheduleManagement });

      await notificationAPI.acceptInvitation(invitationId, allowsScheduleManagement);

      // IMPORTANTE: Recargar roles ANTES de recargar la página
      // El backend ya invalidó el caché en acceptInvitation, así que obtendremos datos frescos
      await loadUserRoles();

      // Recargar completamente la página para refrescar todo el estado de la UI
      // Esto garantiza que todos los componentes (Navbar, Subheader, etc.)
      // se actualicen con los nuevos roles
      window.location.reload();

    } catch (err) {
      logger.error('[InvitationsPage] Error accepting invitation', err);
      const errorMessage = err.response?.data?.message || err.message || 'Error al aceptar la invitación';
      showToast(errorMessage, 'error');
      setProcessingId(null);
    }
    // No ponemos finally aquí porque estamos redirigiendo
  };

  /**
   * Rechaza una invitación.
   */
  const handleReject = async (invitationId) => {
    if (processingId) return; // Prevenir doble click
    
    if (!await showConfirm('¿Estás seguro de que quieres rechazar esta invitación?', { title: 'Rechazar invitación', confirmText: 'Rechazar', danger: true })) {
      return;
    }
    
    setProcessingId(invitationId);
    
    try {
      await notificationAPI.rejectInvitation(invitationId);
      showToast('Invitación rechazada', 'success');
      await loadInvitations();
    } catch (err) {
      logger.error('Error rejecting invitation', err);
      showToast('Error al rechazar la invitación. Por favor, intenta de nuevo.', 'error');
    } finally {
      setProcessingId(null);
    }
  };

  /**
   * Formatea fecha de expiración.
   */
  const formatExpirationDate = (dateString) => {
    if (!dateString) return null;
    
    const date = new Date(dateString);
    const now = new Date();
    const diffMs = date - now;
    const diffDays = Math.ceil(diffMs / (1000 * 60 * 60 * 24));
    
    if (diffDays < 0) return 'Expirada';
    if (diffDays === 0) return 'Expira hoy';
    if (diffDays === 1) return 'Expira mañana';
    return `Expira en ${diffDays} días`;
  };

  /**
   * Verifica si una invitación está expirada.
   */
  const isExpired = (expiresAt) => {
    if (!expiresAt) return false;
    return new Date(expiresAt) < new Date();
  };

  if (loading) {
    return (
      <div className="invitations-page">
        <div className="invitations-header">
          <h1>Invitaciones</h1>
          <p>Gestiona tus invitaciones para unirte a empresas como profesional</p>
        </div>
        <div className="invitations-content">
          <div className="invitations-loading">
            <LoadingSpinnerBlock minHeight="240px" />
          </div>
        </div>
      </div>
    );
  }

  if (error) {
    return (
      <div className="invitations-page">
        <div className="invitations-header">
          <h1>Invitaciones</h1>
          <p>Gestiona tus invitaciones para unirte a empresas como profesional</p>
        </div>
        <div className="invitations-content">
          <div className="invitations-error">
            <div className="invitations-error-icon"><AlertTriangle className="vinda-icon" size={32} /></div>
            <h2>Error al cargar invitaciones</h2>
            <p>{error}</p>
            <button className="btn-primary" onClick={loadInvitations}>
              Reintentar
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="invitations-page">
      <div className="invitations-header">
        <h1>Invitaciones</h1>
        <p>Gestiona tus invitaciones para unirte a empresas como profesional</p>
      </div>

      <div className="invitations-content">
        {invitations.length === 0 ? (
          <div className="invitations-empty">
            <div className="invitations-empty-icon"><Mail className="vinda-icon" size={40} /></div>
            <h2>No tenés invitaciones pendientes</h2>
            <p>Cuando recibas invitaciones para unirte a empresas, van a aparecer acá</p>
            <button 
              className="btn-primary"
              onClick={() => navigate('/notifications')}
            >
              Ver notificaciones
            </button>
          </div>
        ) : (
          <div className="invitations-list">
            {invitations.map((invitation) => {
              const expired = isExpired(invitation.expiresAt);
              const expirationText = formatExpirationDate(invitation.expiresAt);
              
              return (
                <div
                  key={invitation.id}
                  id={`invitation-${invitation.id}`}
                  className={`invitation-card ${expired ? 'invitation-card-expired' : ''}`}
                >
                  {/* Icono empresa */}
                  <div className="invitation-card-icon">
                    <div className="invitation-icon-wrapper">
                      <Building2 className="vinda-icon" size={28} />
                    </div>
                  </div>

                  {/* Contenido */}
                  <div className="invitation-card-content">
                    <h3 className="invitation-card-title">
                      Invitación de {invitation.companyName}
                    </h3>

                    <p className="invitation-card-description">
                      {/* Rol parametrizado: default "profesional" si targetRole es null/undefined (retrocompat con invitaciones pre-b86abbf4) */}
                      <strong>{invitation.inviterName}</strong> te ha invitado a unirte
                      como {invitation.targetRole === 'SUPERVISOR' ? 'supervisor' : 'profesional'} a <strong>{invitation.companyName}</strong>
                    </p>

                    {invitation.message && (
                      <p className="invitation-card-message">
                        "{invitation.message}"
                      </p>
                    )}

                    <div className="invitation-card-meta">
                      <span className="invitation-meta-item">
                        <Calendar size={14} className="inv-icon-inline" />
                        Enviada el {new Date(invitation.createdAt).toLocaleDateString('es-AR', {
                          day: 'numeric',
                          month: 'long',
                          year: 'numeric'
                        })}
                      </span>
                      
                      {expirationText && (
                        <span className={`invitation-meta-item ${expired ? 'invitation-meta-expired' : 'invitation-meta-expiring'}`}>
                          <Clock size={14} className="inv-icon-inline" />
                          {expirationText}
                        </span>
                      )}
                    </div>
                  </div>

                  {/* Acciones */}
                  <div className="invitation-card-actions">
                    {!expired ? (
                      <>
                        <div className="schedule-permission-section">
                          <label className="schedule-permission-checkbox">
                            <input
                              type="checkbox"
                              checked={schedulePermissions[invitation.id] || false}
                              onChange={(e) => setSchedulePermissions({
                                ...schedulePermissions,
                                [invitation.id]: e.target.checked
                              })}
                              disabled={processingId === invitation.id}
                            />
                            <span className="checkbox-label">
                              <CheckCircle size={16} className="inv-icon-inline--lg" />
                              Permitir que la empresa gestione mis horarios con total libertad
                            </span>
                          </label>
                          <p className="schedule-permission-hint">
                            {schedulePermissions[invitation.id] 
                              ? <><ThumbsUp size={14} className="inv-icon-inline" /> La empresa podrá actualizar tus horarios directamente.</>
                              : <><AlertTriangle size={14} className="inv-icon-inline" /> Deberás aprobar cada cambio de horario que la empresa proponga.</>}
                          </p>
                        </div>
                        <div className="invitation-buttons">
                          <button
                            className="btn-accept"
                            onClick={() => handleAccept(invitation.id)}
                            disabled={processingId === invitation.id}
                          >
                            {processingId === invitation.id ? 'Procesando...' : <><Check className="vinda-icon" size={16} /> Aceptar</>}
                          </button>
                          <button
                            className="btn-reject"
                            onClick={() => handleReject(invitation.id)}
                            disabled={processingId === invitation.id}
                          >
                            {processingId === invitation.id ? 'Procesando...' : <><X className="vinda-icon" size={16} /> Rechazar</>}
                          </button>
                        </div>
                      </>
                    ) : (
                      <div className="invitation-expired-badge">
                        Expirada
                      </div>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
};

export default InvitationsPage;

