/**
 * MercadoPagoConnect
 *
 * Muestra el estado de conexión de MercadoPago de la empresa y permite
 * conectar o desconectar la cuenta. Va en el dashboard del owner (Settings > Integraciones).
 *
 * Decisiones de diseño:
 * - D2: OAuth Marketplace — el dinero va al owner, VINDA no lo toca
 * - D3: Cada estudio conecta su propia cuenta MP
 */
import React, { useEffect, useState, useCallback } from 'react';
import { getMPStatus, disconnectMP, initiateConnect, getMpAccountInfo } from '../../services/api/paymentAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import DisconnectMpConfirmModal from './DisconnectMpConfirmModal';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import Skeleton from '../ui/Skeleton';
import './MercadoPagoConnect.css';

export const MercadoPagoConnect = ({ companyId }) => {
  const [status, setStatus] = useState(null);   // null = cargando
  const [loading, setLoading] = useState(true);
  const [disconnecting, setDisconnecting] = useState(false);
  // Estado del modal de confirmación de desconexión (Q3=B: aviso enriquecido con pendientes)
  const [showDisconnectModal, setShowDisconnectModal] = useState(false);

  // Estado del resumen de cuenta MP (visible solo cuando está conectado)
  const [accountInfo, setAccountInfo] = useState(null);
  // loadingAccountInfo: true mientras la llamada a /account-info está en vuelo
  const [loadingAccountInfo, setLoadingAccountInfo] = useState(false);
  // accountInfoError: mensaje de error si /account-info falló (no rompe la UX principal)
  const [accountInfoError, setAccountInfoError] = useState(null);

  const loadStatus = useCallback(async () => {
    try {
      setLoading(true);
      const data = await getMPStatus();
      setStatus(data);
    } catch (err) {
      logger.error('Error loading MP status', err);
      showToast('Error al verificar estado de MercadoPago', 'error');
    } finally {
      setLoading(false);
    }
  }, []);

  // Carga los datos de la cuenta cuando la empresa tiene MP conectado.
  // Se llama después de confirmar que status.connected === true para no hacer
  // la llamada innecesaria cuando el dueño aún no conectó MP.
  const loadAccountInfo = useCallback(async () => {
    setLoadingAccountInfo(true);
    setAccountInfoError(null);
    try {
      const data = await getMpAccountInfo();
      setAccountInfo(data);
    } catch (err) {
      logger.error('Error loading MP account info', err);
      // Error no crítico: la conexión sigue activa aunque falle la info extra.
      // No mostramos toast — el mensaje inline es suficiente para no alarmar al dueño.
      setAccountInfoError('No pudimos obtener la información de la cuenta. La conexión sigue activa.');
    } finally {
      setLoadingAccountInfo(false);
    }
  }, []);

  useEffect(() => {
    loadStatus();

    // If the user returns from MP OAuth (URL has ?mp_connected=true), reload status
    const params = new URLSearchParams(window.location.search);
    if (params.get('mp_connected') === 'true') {
      showToast('¡MercadoPago conectado exitosamente!', 'success');
      // Clean the URL param without reload
      window.history.replaceState({}, '', window.location.pathname);
    } else if (params.get('mp_error')) {
      showToast('Error al conectar MercadoPago. Intentá de nuevo.', 'error');
      window.history.replaceState({}, '', window.location.pathname);
    }
  }, [loadStatus]);

  // Cargar datos de cuenta solo cuando confirmamos que está conectado.
  // Separado del useEffect de status para no bloquear el render principal.
  useEffect(() => {
    if (status?.connected === true) {
      loadAccountInfo();
    } else {
      // Si el estado cambió a desconectado (ej: después de disconnect), limpiamos los datos
      setAccountInfo(null);
      setAccountInfoError(null);
    }
  }, [status?.connected, loadAccountInfo]);

  const handleConnect = async () => {
    try {
      await initiateConnect();
    } catch (err) {
      showToast('Error al iniciar conexión con MercadoPago: ' + err.message, 'error');
    }
  };

  // Abre el modal enriquecido en lugar del window.confirm nativo (Q3=B 2026-05-10)
  const handleDisconnect = () => {
    setShowDisconnectModal(true);
  };

  // Callback del modal — se ejecuta solo si el owner confirmó la desconexión
  const handleDisconnectConfirmed = async () => {
    setShowDisconnectModal(false);
    try {
      setDisconnecting(true);
      await disconnectMP();
      showToast('MercadoPago desconectado', 'success');
      setStatus({ connected: false });
    } catch (err) {
      showToast('Error al desconectar: ' + err.message, 'error');
    } finally {
      setDisconnecting(false);
    }
  };

  if (loading) {
    // LoadingSpinnerBlock del design system — reemplaza texto plano sin feedback visual (WAVE H5).
    return (
      <div className="mpc-loading">
        <LoadingSpinnerBlock minHeight="120px" />
        <p style={{ textAlign: 'center', color: 'var(--color-text-secondary)', fontSize: 'var(--text-sm)' }}>
          Verificando estado de MercadoPago...
        </p>
      </div>
    );
  }

  const connected = status?.connected === true;

  return (
    <>
    {/* Modal de confirmación enriquecido con count + monto pendientes (Q3=B 2026-05-10) */}
    <DisconnectMpConfirmModal
      isOpen={showDisconnectModal}
      onClose={() => setShowDisconnectModal(false)}
      onConfirm={handleDisconnectConfirmed}
      companyId={companyId}
    />
    <div className={`mpc-card${connected ? ' mpc-card--connected' : ''}`}>
      {/* MP Logo / Icon */}
      <div className={`mpc-icon${connected ? ' mpc-icon--connected' : ''}`}>

      </div>

      {/* Info */}
      <div className="mpc-info">
        <div className="mpc-title">
          MercadoPago
          {connected && <span className="mpc-connected-badge">Conectado</span>}
        </div>
        <div className="mpc-desc">
          {connected
            ? `Cuenta vinculada. Los clientes pueden pagar señas online y el dinero va directo a tu cuenta.`
            : `Conectá tu cuenta para que los clientes puedan pagar señas online. El dinero va directo a vos — VINDA no cobra comisión.`
          }
        </div>
        {connected && status?.mpUserId && (
          <div className="mpc-account-id">ID de cuenta: {status.mpUserId}</div>
        )}

        {/* Resumen de cuenta MP — solo visible cuando está conectado */}
        {connected && (
          <div className="mpc-account-summary">
            <div className="mpc-account-summary__title">Cuenta vinculada:</div>
            {loadingAccountInfo && (
              // Skeleton mientras se carga la info de la cuenta (no bloqueamos todo el componente)
              <div className="mpc-account-summary__skeleton">
                <Skeleton width="80%" height="14px" style={{ marginBottom: '6px' }} />
                <Skeleton width="60%" height="14px" style={{ marginBottom: '6px' }} />
                <Skeleton width="70%" height="14px" />
              </div>
            )}
            {!loadingAccountInfo && accountInfoError && (
              // Error no crítico: la conexión sigue activa, solo falla la info extra
              <p className="mpc-account-summary__error">{accountInfoError}</p>
            )}
            {!loadingAccountInfo && accountInfo && (
              <dl className="mpc-account-summary__list">
                {accountInfo.email && (
                  <div className="mpc-account-summary__row">
                    <dt>Correo</dt>
                    <dd>{accountInfo.email}</dd>
                  </div>
                )}
                {accountInfo.fullName && (
                  <div className="mpc-account-summary__row">
                    <dt>Titular</dt>
                    <dd>{accountInfo.fullName}</dd>
                  </div>
                )}
                {accountInfo.nickname && (
                  <div className="mpc-account-summary__row">
                    <dt>Apodo</dt>
                    <dd>{accountInfo.nickname}</dd>
                  </div>
                )}
                {accountInfo.mpUserId && (
                  <div className="mpc-account-summary__row">
                    <dt>ID MP</dt>
                    <dd>{accountInfo.mpUserId}</dd>
                  </div>
                )}
                {accountInfo.countryId && (
                  <div className="mpc-account-summary__row">
                    <dt>País</dt>
                    <dd>{accountInfo.countryId}</dd>
                  </div>
                )}
              </dl>
            )}
          </div>
        )}
      </div>

      {/* Action button */}
      <div className="mpc-action">
        {connected ? (
          <button
            onClick={handleDisconnect}
            disabled={disconnecting}
            className="mpc-btn-disconnect"
          >
            {disconnecting ? 'Desconectando...' : 'Desconectar'}
          </button>
        ) : (
          <button onClick={handleConnect} className="mpc-btn-connect">
            Conectar MercadoPago
          </button>
        )}
      </div>
    </div>
    </>
  );
};

export default MercadoPagoConnect;
