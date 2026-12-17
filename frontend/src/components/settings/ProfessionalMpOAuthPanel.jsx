/**
 * ProfessionalMpOAuthPanel
 *
 * Panel para que el owner conecte/desconecte la cuenta de MercadoPago de cada profesional.
 * LF-6 (2026-04-28) — Camino B: cada profesional conecta su cuenta MP vía OAuth.
 *
 * Cuándo mostrar:
 * - Tab "Integraciones" en CompanySettings, DEBAJO de MercadoPagoConnect (empresa).
 * - Solo visible cuando la empresa tiene MP conectado (prerequisito para el split).
 *
 * Anti-patrón: NO hardcodear alias ni destinos. Cada profesional configura vía UI.
 */
import React, { useEffect, useState, useCallback } from 'react';
import {
  getProfessionalMpOAuthStatus,
  initiateProfessionalMpConnect,
  disconnectProfessionalMp,
  updateProfessionalPayoutAlias,
} from '../../services/api/paymentAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './ProfessionalMpOAuthPanel.css';

/**
 * @param {Object} props
 * @param {number}   props.companyId        - ID de la empresa del owner
 * @param {Array}    props.professionals    - Lista [{ id, fullName }] de profesionales de la empresa
 */
export const ProfessionalMpOAuthPanel = ({ companyId, professionals = [] }) => {
  // statuses: { [professionalId]: { mpConnected, marketplaceSplitActive, mpUserId, payoutAliasLabel, mpTokenExpiresAt } | null }
  const [statuses, setStatuses] = useState({});
  const [loading, setLoading] = useState(false);
  // Track which professional is being connected/disconnected
  const [actionInProgress, setActionInProgress] = useState({});
  // Inline alias edit state
  const [aliasEdits, setAliasEdits] = useState({});

  const loadAllStatuses = useCallback(async () => {
    if (!professionals.length || !companyId) return;
    setLoading(true);
    try {
      const results = await Promise.allSettled(
        professionals.map(async (prof) => {
          const status = await getProfessionalMpOAuthStatus(companyId, prof.id);
          return { id: prof.id, status };
        })
      );
      const map = {};
      results.forEach((result) => {
        if (result.status === 'fulfilled') {
          const { id, status } = result.value;
          map[id] = status;
        }
      });
      setStatuses(map);
    } catch (err) {
      logger.error('Error loading professional MP statuses', err);
    } finally {
      setLoading(false);
    }
  }, [companyId, professionals]);

  useEffect(() => {
    loadAllStatuses();

    // If returning from MP OAuth for a professional
    const params = new URLSearchParams(window.location.search);
    if (params.get('prof_mp_connected') === 'true') {
      showToast('¡MercadoPago del profesional conectado exitosamente!', 'success');
      window.history.replaceState({}, '', window.location.pathname);
      loadAllStatuses();
    } else if (params.get('prof_mp_error')) {
      showToast('Error al conectar MercadoPago del profesional. Intentá de nuevo.', 'error');
      window.history.replaceState({}, '', window.location.pathname);
    }
  }, [loadAllStatuses]);

  const handleConnect = async (professionalId) => {
    setActionInProgress((prev) => ({ ...prev, [professionalId]: 'connecting' }));
    try {
      await initiateProfessionalMpConnect(companyId, professionalId);
      // initiateProfessionalMpConnect navigates away — this won't execute on redirect
    } catch (err) {
      logger.error('Error initiating professional MP OAuth', err);
      showToast('Error al iniciar la conexión de MercadoPago. Intentá de nuevo.', 'error');
    } finally {
      setActionInProgress((prev) => ({ ...prev, [professionalId]: null }));
    }
  };

  const handleDisconnect = async (professionalId, professionalName) => {
    if (!window.confirm(`¿Seguro que querés desconectar MercadoPago de ${professionalName}? Los pagos futuros irán a la cuenta de la empresa.`)) {
      return;
    }
    setActionInProgress((prev) => ({ ...prev, [professionalId]: 'disconnecting' }));
    try {
      await disconnectProfessionalMp(companyId, professionalId);
      showToast(`MercadoPago de ${professionalName} desconectado.`, 'success');
      await loadAllStatuses();
    } catch (err) {
      logger.error('Error disconnecting professional MP', err);
      showToast('Error al desconectar. Intentá de nuevo.', 'error');
    } finally {
      setActionInProgress((prev) => ({ ...prev, [professionalId]: null }));
    }
  };

  const handleSaveAlias = async (professionalId, professionalName) => {
    const alias = aliasEdits[professionalId] ?? '';
    setActionInProgress((prev) => ({ ...prev, [professionalId]: 'saving-alias' }));
    try {
      await updateProfessionalPayoutAlias(companyId, professionalId, alias.trim());
      showToast(`Alias actualizado para ${professionalName}.`, 'success');
      // Update local status
      setStatuses((prev) => ({
        ...prev,
        [professionalId]: {
          ...(prev[professionalId] || {}),
          payoutAliasLabel: alias.trim() || null,
        },
      }));
      setAliasEdits((prev) => ({ ...prev, [professionalId]: undefined }));
    } catch (err) {
      logger.error('Error saving alias', err);
      showToast('Error al guardar el alias. Intentá de nuevo.', 'error');
    } finally {
      setActionInProgress((prev) => ({ ...prev, [professionalId]: null }));
    }
  };

  if (!professionals.length) {
    return (
      <div className="prof-mp-panel">
        <p className="prof-mp-empty">No hay profesionales en la empresa para configurar.</p>
      </div>
    );
  }

  return (
    <div className="prof-mp-panel">
      <div className="prof-mp-header">
        <h3 className="prof-mp-title">MercadoPago por profesional</h3>
        <p className="prof-mp-description">
          Cuando un profesional conecta su cuenta de MercadoPago, los pagos de sus turnos
          van directamente a su cuenta. Si no está conectado, los pagos van a la cuenta de la empresa.
        </p>
      </div>

      {loading ? (
        <div className="prof-mp-loading">Cargando estados...</div>
      ) : (
        <ul className="prof-mp-list">
          {professionals.map((prof) => {
            const status = statuses[prof.id];
            const inProgress = actionInProgress[prof.id];
            const isConnected = status?.mpConnected;
            const isSplitActive = status?.marketplaceSplitActive;
            const aliasEditValue = aliasEdits[prof.id] ?? status?.payoutAliasLabel ?? '';
            const isEditingAlias = prof.id in aliasEdits;

            return (
              <li key={prof.id} className="prof-mp-item">
                <div className="prof-mp-item-header">
                  <span className="prof-mp-name">{prof.fullName}</span>
                  <span className={`prof-mp-badge ${isConnected ? 'badge-connected' : 'badge-disconnected'}`}>
                    {isConnected ? 'Conectado' : 'Sin conectar'}
                  </span>
                  {isSplitActive && (
                    <span className="prof-mp-badge badge-split-active">Split activo</span>
                  )}
                </div>

                {isConnected && status?.mpUserId && (
                  <p className="prof-mp-meta">
                    Cuenta MP: {status.mpUserId}
                    {status.payoutAliasLabel && (
                      <span className="prof-mp-alias"> · Alias: {status.payoutAliasLabel}</span>
                    )}
                  </p>
                )}

                <div className="prof-mp-actions">
                  {isConnected ? (
                    <>
                      {/* Alias label edit — informativo, no el alias real de CBU */}
                      <div className="prof-mp-alias-edit">
                        <input
                          type="text"
                          className="prof-mp-alias-input"
                          placeholder="Etiqueta de alias (ej: barbie.psi)"
                          value={aliasEditValue}
                          onChange={(e) =>
                            setAliasEdits((prev) => ({ ...prev, [prof.id]: e.target.value }))
                          }
                          maxLength={50}
                        />
                        {isEditingAlias && (
                          <button
                            className="prof-mp-btn btn-save-alias"
                            onClick={() => handleSaveAlias(prof.id, prof.fullName)}
                            disabled={inProgress === 'saving-alias'}
                          >
                            {inProgress === 'saving-alias' ? 'Guardando...' : 'Guardar'}
                          </button>
                        )}
                      </div>

                      <button
                        className="prof-mp-btn btn-disconnect"
                        onClick={() => handleDisconnect(prof.id, prof.fullName)}
                        disabled={!!inProgress}
                      >
                        {inProgress === 'disconnecting' ? 'Desconectando...' : 'Desconectar'}
                      </button>
                    </>
                  ) : (
                    <button
                      className="prof-mp-btn btn-connect"
                      onClick={() => handleConnect(prof.id)}
                      disabled={!!inProgress}
                    >
                      {inProgress === 'connecting' ? 'Redirigiendo...' : 'Conectar MercadoPago'}
                    </button>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
};

export default ProfessionalMpOAuthPanel;
