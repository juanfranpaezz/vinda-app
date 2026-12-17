/**
 * GoogleCalendarConnect
 *
 * Card de integración Google Calendar para el settings del profesional.
 * Muestra estado (conectado/desconectado) y permite conectar o desconectar.
 *
 * Flujo OAuth:
 *   1. Click "Conectar" → llama GET /api/gcal/connect → backend devuelve authUrl
 *   2. window.location = authUrl → Google OAuth consent screen
 *   3. Google redirige al backend /api/gcal/callback
 *   4. Backend redirige a /settings/integrations?gcal=success|error
 *   5. Este componente reacciona al query param via prop onQueryParam
 *
 * Props:
 *   companyId  {number}  - empresa actual del profesional (required for all API calls)
 *   queryParam {string|null}  - valor del query param ?gcal= ("success", "error", null)
 */
import React, { useEffect, useState, useCallback } from 'react';
import { getGCalStatus, initiateGCalConnect, disconnectGCal } from '../../services/api/gcalAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './GoogleCalendarConnect.css';

const GoogleCalendarConnect = ({ companyId, queryParam }) => {
  const [status, setStatus] = useState(null);   // null = cargando
  const [loading, setLoading] = useState(true);
  const [disconnecting, setDisconnecting] = useState(false);

  const loadStatus = useCallback(async () => {
    if (!companyId) return;
    try {
      setLoading(true);
      const data = await getGCalStatus(companyId);
      setStatus(data);
    } catch (err) {
      // 401 means session expired — httpClient already emits session-expired event
      if (err.status === 401) {
        showToast('Debe iniciar sesión para ver el estado de Google Calendar', 'error');
      } else {
        logger.error('Error loading GCal status', err);
        showToast('Error al verificar estado de Google Calendar', 'error');
      }
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  // Load status on mount
  useEffect(() => {
    loadStatus();
  }, [loadStatus]);

  // React to OAuth callback result passed via query param (no polling needed —
  // backend already completed the flow and redirected with the result)
  useEffect(() => {
    if (queryParam === 'success') {
      showToast('¡Google Calendar conectado exitosamente!', 'success');
      // Reload status to reflect the new connection
      loadStatus();
    } else if (queryParam === 'error') {
      showToast('Error al conectar Google Calendar. Intentá de nuevo.', 'error');
    }
    // queryParam only processed on first render of this effect; cleanup handled by parent
  }, [queryParam]); // eslint-disable-line react-hooks/exhaustive-deps

  const handleConnect = async () => {
    try {
      // initiateGCalConnect navigates to Google — no return value expected
      await initiateGCalConnect(companyId);
    } catch (err) {
      showToast('Error al iniciar conexión con Google Calendar: ' + err.message, 'error');
    }
  };

  const handleDisconnect = async () => {
    if (!window.confirm('¿Estás seguro que querés desconectar Google Calendar? Los turnos ya no se sincronizarán automáticamente.')) {
      return;
    }
    try {
      setDisconnecting(true);
      await disconnectGCal(companyId);
      showToast('Google Calendar desconectado', 'success');
      setStatus({ connected: false, scope: null, lastSyncAt: null });
    } catch (err) {
      showToast('Error al desconectar: ' + err.message, 'error');
    } finally {
      setDisconnecting(false);
    }
  };

  if (loading) {
    return <div className="gcc-loading">Verificando estado de Google Calendar...</div>;
  }

  const connected = status?.connected === true;

  // Format last sync date in a readable way for Argentine locale
  const lastSyncLabel = status?.lastSyncAt
    ? new Date(status.lastSyncAt).toLocaleDateString('es-AR', {
        day: '2-digit', month: 'short', year: 'numeric',
        hour: '2-digit', minute: '2-digit',
      })
    : null;

  return (
    <div className={`gcc-card${connected ? ' gcc-card--connected' : ''}`}>
      {/* Google Calendar icon */}
      <div className={`gcc-icon${connected ? ' gcc-icon--connected' : ''}`}>
        <svg viewBox="0 0 48 48" width="28" height="28" aria-hidden="true">
          <path fill={connected ? '#fff' : '#4285F4'} d="M34 6H14v2H8v2H6v28h2v2h4v2h28v-2h4v-2h2V10h-2V8h-6V6z"/>
          <rect x="8" y="12" width="32" height="28" rx="1" fill={connected ? 'rgba(255,255,255,0.15)' : '#fff'}/>
          <path fill={connected ? '#fff' : '#1a73e8'} d="M8 12h32v6H8z"/>
          {/* Calendar grid dots */}
          <circle cx="16" cy="24" r="2" fill={connected ? '#fff' : '#4285F4'}/>
          <circle cx="24" cy="24" r="2" fill={connected ? '#fff' : '#4285F4'}/>
          <circle cx="32" cy="24" r="2" fill={connected ? '#fff' : '#4285F4'}/>
          <circle cx="16" cy="32" r="2" fill={connected ? '#fff' : '#4285F4'}/>
          <circle cx="24" cy="32" r="2" fill={connected ? '#fff' : '#4285F4'}/>
          <circle cx="32" cy="32" r="2" fill={connected ? '#fff' : '#4285F4'}/>
        </svg>
      </div>

      {/* Info */}
      <div className="gcc-info">
        <div className="gcc-title">
          Google Calendar
          {connected && <span className="gcc-connected-badge">Conectado</span>}
        </div>
        <div className="gcc-desc">
          {connected
            ? 'Tus turnos se sincronizan automáticamente con tu Google Calendar. Los clientes aceptados aparecen como eventos.'
            : 'Conectá tu Google Calendar para que tus turnos se sincronicen automáticamente como eventos.'}
        </div>
        {connected && lastSyncLabel && (
          <div className="gcc-meta">Última sincronización: {lastSyncLabel}</div>
        )}
        {connected && status?.scope && (
          <div className="gcc-meta gcc-meta--scope">Permisos: {status.scope}</div>
        )}
      </div>

      {/* Action button */}
      <div className="gcc-action">
        {connected ? (
          <button
            onClick={handleDisconnect}
            disabled={disconnecting}
            className="gcc-btn-disconnect"
          >
            {disconnecting ? 'Desconectando...' : 'Desconectar'}
          </button>
        ) : (
          <button onClick={handleConnect} className="gcc-btn-connect">
            Conectar Google Calendar
          </button>
        )}
      </div>
    </div>
  );
};

export default GoogleCalendarConnect;
