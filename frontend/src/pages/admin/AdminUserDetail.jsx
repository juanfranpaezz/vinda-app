import React, { useState, useEffect, useCallback } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { adminAPI } from '../../services/api/adminAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import StepUpPrompt from '../../components/admin/StepUpPrompt';
import logger from '../../utils/logger';
import './AdminUserDetail.css';
import C from '../../constants/colors';
import { getAppointmentStatusLabel } from '../../utils/statusLabels';

const ROLE_LABELS = {
  CLIENT: 'Cliente',
  ADMINISTRATOR: 'Administrador',
  PROFESSIONAL: 'Profesional',
  OWNER: 'Dueño',
  SUPERVISOR: 'Supervisor',
};

// WAVE-C2 fix CAT05-V024 (audit 2026-04-25): status colors a tokens semánticos
const APPOINTMENT_STATUS_COLORS = {
  CONFIRMED: { bg: 'var(--color-success-bg)', color: 'var(--color-success)' },
  PENDING:   { bg: 'var(--color-warning-bg)', color: 'var(--color-warning)' },
  CANCELLED: { bg: 'var(--color-error-bg)',   color: 'var(--color-error)' },
  COMPLETED: { bg: 'var(--color-info-bg)',    color: 'var(--color-primary)' },
  NO_SHOW:   { bg: 'var(--color-surface)',    color: 'var(--color-text-secondary)' },
  AVAILABLE: { bg: 'var(--color-info-bg)',    color: 'var(--color-primary)' },
};

const formatDate = (dateStr) => {
  if (!dateStr) return '—';
  return new Date(dateStr).toLocaleDateString('es-AR', {
    day: '2-digit', month: '2-digit', year: 'numeric',
  });
};

const formatDateTime = (dateStr) => {
  if (!dateStr) return '—';
  return new Date(dateStr).toLocaleDateString('es-AR', {
    day: '2-digit', month: '2-digit', year: 'numeric',
    hour: '2-digit', minute: '2-digit',
  });
};

export default function AdminUserDetail() {
  const { id } = useParams();
  const navigate = useNavigate();

  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);
  const [actionLoading, setActionLoading] = useState('');
  const [confirmModal, setConfirmModal] = useState(null);
  // Step-up auth state — used for toggleActive (TOGGLE_USER_ACTIVE) and unlockAccount (UNLOCK_ACCOUNT).
  // Pattern mirrors AdminDiscountCodesPage.jsx (the canonical step-up consumer). R-STEP-UP.
  const [stepUpState, setStepUpState] = useState({ open: false, action: '', actionLabel: '', pendingAction: null });

  const loadUser = useCallback(async () => {
    setLoading(true);
    try {
      // A-05 fix: getUserById does not exist in adminAPI — renamed to getUserDetail (matches adminAPI.js:18).
      const data = await adminAPI.getUserDetail(id);
      setUser(data);
    } catch (err) {
      logger.error('Error al cargar el usuario', err);
      showToast('Error al cargar el usuario', 'error');
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => { loadUser(); }, [loadUser]);

  const handleVerifyEmail = async () => {
    setActionLoading('verify');
    try {
      await adminAPI.verifyEmail(id);
      showToast('Email verificado correctamente', 'success');
      loadUser();
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al verificar email', 'error');
    } finally {
      setActionLoading('');
    }
  };

  const handleToggleActive = () => {
    // A-07 fix: toggleActive requires step-up auth (TOGGLE_USER_ACTIVE). Backend returns
    // 403 STEP_UP_REQUIRED if called without X-Action-Token-Id / X-Action-Token headers.
    // Flow: click Desactivar/Activar → StepUpPrompt re-auth → handleStepUpConfirmed
    //   → adminAPI.toggleActive(id, tokenId, rawToken) with step-up headers. R-STEP-UP.
    setStepUpState({
      open: true,
      action: 'TOGGLE_USER_ACTIVE',
      actionLabel: user.active ? `desactivar la cuenta de ${user.email}` : `activar la cuenta de ${user.email}`,
      // pendingAction stores what to do after step-up; captures 'user.active' at click time.
      pendingAction: 'toggle',
    });
  };

  // B-08: unlock account — endpoint POST /{email}/unlock requires step-up (UNLOCK_ACCOUNT). R-STEP-UP.
  const handleUnlockAccount = () => {
    setStepUpState({
      open: true,
      action: 'UNLOCK_ACCOUNT',
      actionLabel: `desbloquear la cuenta de ${user.email}`,
      pendingAction: 'unlock',
    });
  };

  // Shared step-up confirmation handler — dispatches the correct action based on pendingAction.
  const handleStepUpConfirmed = async (tokenId, rawToken) => {
    const { pendingAction } = stepUpState;
    setStepUpState({ open: false, action: '', actionLabel: '', pendingAction: null });
    setActionLoading(pendingAction);
    try {
      if (pendingAction === 'toggle') {
        await adminAPI.toggleActive(id, tokenId, rawToken);
        showToast(user.active ? 'Usuario desactivado' : 'Usuario activado', 'success');
        loadUser();
      } else if (pendingAction === 'unlock') {
        await adminAPI.unlockAccount(user.email, tokenId, rawToken);
        showToast('Cuenta desbloqueada correctamente', 'success');
        loadUser();
      }
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al ejecutar la acción', 'error');
    } finally {
      setActionLoading('');
    }
  };

  const handlePasswordReset = async () => {
    setActionLoading('reset');
    try {
      await adminAPI.sendPasswordReset(id);
      showToast('Email de reset de contraseña enviado', 'success');
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al enviar reset', 'error');
    } finally {
      setActionLoading('');
    }
  };

  if (loading) return <LoadingSpinnerBlock minHeight="320px" />;
  if (!user) return (
    <div className="aud-not-found">
      Usuario no encontrado.
      <br />
      <button style={styles.linkBtn} onClick={() => navigate('/admin/users')}>← Volver</button>
    </div>
  );

  // WAVE-C2 fix CAT05-V024: bg a tokens semánticos
  const roleColor = user.role === 'ADMINISTRATOR'
    ? { bg: 'var(--color-error-bg)', color: C.red }
    : { bg: 'var(--color-info-bg)', color: C.blue };

  return (
    <div className="aud-container">
      {/* Step-up auth modal — required for TOGGLE_USER_ACTIVE and UNLOCK_ACCOUNT. R-STEP-UP. */}
      <StepUpPrompt
        isOpen={stepUpState.open}
        onClose={() => setStepUpState({ open: false, action: '', actionLabel: '', pendingAction: null })}
        onConfirmed={handleStepUpConfirmed}
        action={stepUpState.action}
        actionLabel={stepUpState.actionLabel}
      />

      {/* Breadcrumb */}
      <button className="aud-back" onClick={() => navigate('/admin/users')}>
        ← Usuarios
      </button>

      {/* Header */}
      <div className="aud-header">
        <div className="aud-header-left">
          <div className="aud-avatar">{(user.email || '?')[0].toUpperCase()}</div>
          <div>
            <div className="aud-email">{user.email}</div>
            {user.fullName && <div className="aud-name">{user.fullName}</div>}
            <span
              className="aud-role-badge"
              style={{ background: roleColor.bg, color: roleColor.color }}
            >
              {ROLE_LABELS[user.role] || user.role}
            </span>
          </div>
        </div>

        <div className="aud-actions">
          <button
            className="aud-btn aud-btn-secondary"
            disabled={user.emailVerified || actionLoading === 'verify'}
            onClick={handleVerifyEmail}
            title={user.emailVerified ? 'Email ya verificado' : 'Marcar email como verificado'}
          >
            {actionLoading === 'verify' ? 'Verificando...' : user.emailVerified ? 'Email verificado ' : 'Verificar email'}
          </button>
          <button
            className={`aud-btn ${user.active ? 'aud-btn-danger' : 'aud-btn-primary'}`}
            disabled={actionLoading === 'toggle'}
            onClick={handleToggleActive}
          >
            {actionLoading === 'toggle' ? 'Procesando...' : user.active ? 'Desactivar' : 'Activar'}
          </button>
          {/* B-08: desbloquear cuenta — endpoint POST /{email}/unlock, paso step-up obligatorio.
              Solo mostrar cuando la cuenta está bloqueada (accountLocked === true). R-STEP-UP. */}
          {user.accountLocked && (
            <button
              className="aud-btn aud-btn-secondary"
              disabled={actionLoading === 'unlock'}
              onClick={handleUnlockAccount}
              title="Desbloquear cuenta bloqueada por intentos fallidos"
            >
              {actionLoading === 'unlock' ? 'Desbloqueando...' : ' Desbloquear cuenta'}
            </button>
          )}
          <button
            className="aud-btn aud-btn-secondary"
            disabled={actionLoading === 'reset'}
            onClick={handlePasswordReset}
          >
            {actionLoading === 'reset' ? 'Enviando...' : 'Enviar reset contraseña'}
          </button>
        </div>
      </div>

      {/* Info section */}
      <div className="aud-section">
        <h2 className="aud-section-title">Información del usuario</h2>
        <div className="aud-info-grid">
          <div className="aud-info-item">
            <span className="aud-info-label">Email</span>
            <span className="aud-info-value">{user.email}</span>
          </div>
          <div className="aud-info-item">
            <span className="aud-info-label">Nombre completo</span>
            <span className="aud-info-value">{user.fullName || '—'}</span>
          </div>
          <div className="aud-info-item">
            <span className="aud-info-label">Email verificado</span>
            <span className={`aud-info-value ${user.emailVerified ? 'aud-success' : 'aud-danger'}`}>
              {user.emailVerified ? ' Sí' : ' No'}
            </span>
          </div>
          <div className="aud-info-item">
            <span className="aud-info-label">Estado</span>
            <span className="aud-info-value">
              <span className={`aud-dot ${user.active ? 'aud-dot-green' : 'aud-dot-red'}`} />
              {user.active ? 'Activo' : 'Inactivo'}
            </span>
          </div>
          <div className="aud-info-item">
            <span className="aud-info-label">Registrado</span>
            <span className="aud-info-value">{formatDateTime(user.createdAt)}</span>
          </div>
          <div className="aud-info-item">
            <span className="aud-info-label">Último login</span>
            <span className="aud-info-value">{formatDateTime(user.lastLoginAt)}</span>
          </div>
          {user.phone && (
            <div className="aud-info-item">
              <span className="aud-info-label">Teléfono</span>
              <span className="aud-info-value">{user.phone}</span>
            </div>
          )}
          {/* B-08: mostrar estado de bloqueo solo si la cuenta está bloqueada.
              'accountLocked' viene del UserDetailAdminDTO backend. */}
          {user.accountLocked && (
            <div className="aud-info-item">
              <span className="aud-info-label">Cuenta</span>
              <span className="aud-info-value aud-danger"> Bloqueada por intentos fallidos</span>
            </div>
          )}
        </div>
      </div>

      {/* Company roles */}
      {user.roleAssignments && user.roleAssignments.length > 0 && (
        <div className="aud-section">
          <h2 className="aud-section-title">Empresas</h2>
          <div className="aud-table-wrap">
            <table className="aud-table">
              <thead>
                <tr>
                  <th>Empresa</th>
                  <th>Rol</th>
                  <th>Empresa ID</th>
                </tr>
              </thead>
              <tbody>
                {user.roleAssignments.map((cr, i) => (
                  <tr key={i}>
                    <td>{cr.companyName || '—'}</td>
                    <td>
                      <span className="aud-company-role">{ROLE_LABELS[cr.role] || cr.role}</span>
                    </td>
                    <td className="aud-td-sm--muted">{cr.companyId}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Recent appointments */}
      {user.recentAppointments && user.recentAppointments.length > 0 && (
        <div className="aud-section">
          <h2 className="aud-section-title">Últimos turnos</h2>
          <div className="aud-table-wrap">
            <table className="aud-table">
              <thead>
                <tr>
                  <th>Fecha</th>
                  <th>Servicio</th>
                  <th>Empresa</th>
                  <th>Estado</th>
                </tr>
              </thead>
              <tbody>
                {user.recentAppointments.map((apt) => {
                  // WAVE-C2 fix CAT05-V024: fallback a tokens
                  const sc = APPOINTMENT_STATUS_COLORS[apt.status] || { bg: 'var(--color-surface)', color: 'var(--color-text-secondary)' };
                  return (
                    <tr key={apt.id}>
                      <td className="aud-td-sm">{formatDate(apt.date)} {apt.startTime || ''}</td>
                      <td className="aud-td-sm">{apt.serviceName || '—'}</td>
                      <td className="aud-td-sm--muted">{apt.companyName || '—'}</td>
                      <td>
                        <span
                          className="aud-status-badge"
                          style={{ background: sc.bg, color: sc.color }}
                        >
                          {getAppointmentStatusLabel(apt.status)}
                        </span>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Confirm modal */}
      {confirmModal && (
        <div className="aud-overlay">
          <div className="aud-modal">
            <h3 className="aud-modal-title">{confirmModal.title}</h3>
            <p className="aud-modal-msg">{confirmModal.message}</p>
            <div className="aud-modal-actions">
              <button className="aud-btn aud-btn-secondary" onClick={() => setConfirmModal(null)}>
                Cancelar
              </button>
              <button className="aud-btn aud-btn-danger" onClick={confirmModal.onConfirm}>
                Confirmar
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

// WAVE-C2 fix CAT05-V024: link color a token brand
const styles = {
  linkBtn: {
    border: 'none',
    background: 'none',
    color: 'var(--color-primary)',
    cursor: 'pointer',
    fontSize: 14,
    marginTop: 12,
  },
};
