/**
 * ProfessionalPaypalPanel
 *
 * Panel para que el owner conecte/desconecte las credenciales PayPal de cada profesional empleado.
 * LF-7 Q3=B (2026-05-16) — modelo Laura: cada profesional puede recibir el saldo restante en USD
 * en su propia cuenta PayPal Business.
 *
 * A diferencia del MP OAuth panel, NO hay handshake con PayPal: el owner pega manualmente clientId
 * y clientSecret del profesional (PayPal NO ofrece OAuth Connect simple V1.0).
 *
 * Cuándo mostrar:
 * - Tab "Integraciones" en CompanySettings, DEBAJO del PaypalConnect (empresa).
 * - Solo visible si la empresa tiene PayPal conectado (prerequisito).
 *
 * Anti-patrón: NO hardcodear credenciales — cada profesional configura las suyas.
 */
import React, { useEffect, useState, useCallback } from 'react';
import {
  getProfessionalPaypalStatus,
  connectProfessionalPaypal,
  disconnectProfessionalPaypal,
  updateProfessionalPaypalAlias,
} from '../../services/api/paymentAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './ProfessionalPaypalPanel.css';

// CEO 2026-05-16: en producción solo modo LIVE (sandbox queda pendiente para testing interno).
const PAYPAL_MIN_LEN = 60;

export const ProfessionalPaypalPanel = ({ companyId, professionals = [] }) => {
  const [statuses, setStatuses] = useState({});
  const [loading, setLoading] = useState(false);
  const [actionInProgress, setActionInProgress] = useState({});
  // Cada profesional tiene su propio formulario de conexión inline
  const [forms, setForms] = useState({});
  const [aliasEdits, setAliasEdits] = useState({});

  const loadAllStatuses = useCallback(async () => {
    if (!professionals.length || !companyId) return;
    setLoading(true);
    try {
      const results = await Promise.allSettled(
        professionals.map(async (prof) => {
          const status = await getProfessionalPaypalStatus(companyId, prof.id);
          return { id: prof.id, status };
        })
      );
      const map = {};
      results.forEach((r) => {
        if (r.status === 'fulfilled') {
          map[r.value.id] = r.value.status;
        }
      });
      setStatuses(map);
    } catch (err) {
      logger.error('Error loading professional PayPal statuses', err);
    } finally {
      setLoading(false);
    }
  }, [companyId, professionals]);

  useEffect(() => {
    loadAllStatuses();
  }, [loadAllStatuses]);

  const updateForm = (professionalId, field, value) => {
    setForms((prev) => ({
      ...prev,
      [professionalId]: { ...(prev[professionalId] || {}), [field]: value },
    }));
  };

  const handleConnect = async (professionalId, professionalName) => {
    const form = forms[professionalId] || {};
    const { paypalClientId = '', paypalClientSecret = '', payoutAliasLabel = '' } = form;

    if (paypalClientId.length < PAYPAL_MIN_LEN || paypalClientSecret.length < PAYPAL_MIN_LEN) {
      showToast(`El Client ID y el Secret deben tener al menos ${PAYPAL_MIN_LEN} caracteres.`, 'error');
      return;
    }

    setActionInProgress((p) => ({ ...p, [professionalId]: 'connecting' }));
    try {
      await connectProfessionalPaypal(companyId, professionalId, {
        paypalClientId: paypalClientId.trim(),
        paypalClientSecret: paypalClientSecret.trim(),
        paypalMode: 'LIVE',
        payoutAliasLabel: payoutAliasLabel.trim() || null,
      });
      showToast(`PayPal de ${professionalName} conectado.`, 'success');
      // Limpiar formulario y recargar estados
      setForms((prev) => ({ ...prev, [professionalId]: {} }));
      await loadAllStatuses();
    } catch (err) {
      logger.error('Error connecting professional PayPal', err);
      const msg = err?.response?.data?.message || 'Error al conectar PayPal del profesional. Verificá las credenciales y el modo.';
      showToast(msg, 'error');
    } finally {
      setActionInProgress((p) => ({ ...p, [professionalId]: null }));
    }
  };

  const handleDisconnect = async (professionalId, professionalName) => {
    if (!window.confirm(`¿Seguro que querés desconectar PayPal de ${professionalName}? Los pagos USD del resto irán a la cuenta de la empresa.`)) {
      return;
    }
    setActionInProgress((p) => ({ ...p, [professionalId]: 'disconnecting' }));
    try {
      await disconnectProfessionalPaypal(companyId, professionalId);
      showToast(`PayPal de ${professionalName} desconectado.`, 'success');
      await loadAllStatuses();
    } catch (err) {
      logger.error('Error disconnecting professional PayPal', err);
      showToast('Error al desconectar. Intentá de nuevo.', 'error');
    } finally {
      setActionInProgress((p) => ({ ...p, [professionalId]: null }));
    }
  };

  const handleSaveAlias = async (professionalId, professionalName) => {
    const alias = aliasEdits[professionalId] ?? '';
    setActionInProgress((p) => ({ ...p, [professionalId]: 'saving-alias' }));
    try {
      await updateProfessionalPaypalAlias(companyId, professionalId, alias.trim());
      showToast(`Alias actualizado para ${professionalName}.`, 'success');
      setStatuses((prev) => ({
        ...prev,
        [professionalId]: {
          ...(prev[professionalId] || {}),
          payoutAliasLabel: alias.trim() || null,
        },
      }));
      setAliasEdits((prev) => ({ ...prev, [professionalId]: undefined }));
    } catch (err) {
      logger.error('Error saving PayPal alias', err);
      showToast('Error al guardar el alias. Intentá de nuevo.', 'error');
    } finally {
      setActionInProgress((p) => ({ ...p, [professionalId]: null }));
    }
  };

  if (!professionals.length) {
    return (
      <div className="prof-paypal-panel">
        <p className="prof-paypal-empty">No hay profesionales en la empresa para configurar.</p>
      </div>
    );
  }

  return (
    <div className="prof-paypal-panel">
      <div className="prof-paypal-header">
        <h3 className="prof-paypal-title">PayPal por profesional</h3>
        <p className="prof-paypal-description">
          Cuando un profesional tiene cuenta PayPal cargada, el saldo restante en dólares de sus
          turnos va a su cuenta. Si no, va a la cuenta de la empresa.
        </p>
      </div>

      {loading ? (
        <div className="prof-paypal-loading">Cargando estados...</div>
      ) : (
        <ul className="prof-paypal-list">
          {professionals.map((prof) => {
            const status = statuses[prof.id] || {};
            const inProgress = actionInProgress[prof.id];
            const isConfigured = status.paypalConfigured;
            const isSplitActive = status.paypalSplitActive;
            const form = forms[prof.id] || {};
            const aliasEditValue = aliasEdits[prof.id] ?? status.payoutAliasLabel ?? '';
            const isEditingAlias = prof.id in aliasEdits;

            return (
              <li key={prof.id} className="prof-paypal-item">
                <div className="prof-paypal-item-header">
                  <span className="prof-paypal-name">{prof.fullName}</span>
                  <span className={`prof-paypal-badge ${isConfigured ? 'badge-connected' : 'badge-disconnected'}`}>
                    {isConfigured ? 'Conectado' : 'Sin conectar'}
                  </span>
                  {isSplitActive && (
                    <span className="prof-paypal-badge badge-split-active">Split activo</span>
                  )}
                </div>

                {isConfigured && (
                  <p className="prof-paypal-meta">
                    Cuenta PayPal: {status.clientIdMasked}
                    {status.merchantId && <span> · ID: {status.merchantId}</span>}
                    {status.payoutAliasLabel && (
                      <span> · Alias: {status.payoutAliasLabel}</span>
                    )}
                  </p>
                )}

                <div className="prof-paypal-actions">
                  {isConfigured ? (
                    <>
                      <div className="prof-paypal-alias-edit">
                        <input
                          type="text"
                          className="prof-paypal-alias-input"
                          placeholder="Alias informativo (ej: barbie@gmail.com)"
                          value={aliasEditValue}
                          onChange={(e) =>
                            setAliasEdits((p) => ({ ...p, [prof.id]: e.target.value }))
                          }
                          maxLength={100}
                        />
                        {isEditingAlias && (
                          <button
                            className="prof-paypal-btn btn-save-alias"
                            onClick={() => handleSaveAlias(prof.id, prof.fullName)}
                            disabled={inProgress === 'saving-alias'}
                          >
                            {inProgress === 'saving-alias' ? 'Guardando...' : 'Guardar'}
                          </button>
                        )}
                      </div>

                      <button
                        className="prof-paypal-btn btn-disconnect"
                        onClick={() => handleDisconnect(prof.id, prof.fullName)}
                        disabled={!!inProgress}
                      >
                        {inProgress === 'disconnecting' ? 'Desconectando...' : 'Desconectar'}
                      </button>
                    </>
                  ) : (
                    <div className="prof-paypal-connect-form">
                      <input
                        type="text"
                        className="prof-paypal-input"
                        placeholder="Client ID de PayPal (60+ caracteres)"
                        value={form.paypalClientId || ''}
                        onChange={(e) => updateForm(prof.id, 'paypalClientId', e.target.value)}
                      />
                      <input
                        type="password"
                        className="prof-paypal-input"
                        placeholder="Client Secret de PayPal"
                        value={form.paypalClientSecret || ''}
                        onChange={(e) => updateForm(prof.id, 'paypalClientSecret', e.target.value)}
                      />
                      <input
                        type="text"
                        className="prof-paypal-input"
                        placeholder="Alias informativo (opcional)"
                        value={form.payoutAliasLabel || ''}
                        onChange={(e) => updateForm(prof.id, 'payoutAliasLabel', e.target.value)}
                        maxLength={100}
                      />
                      <button
                        className="prof-paypal-btn btn-connect"
                        onClick={() => handleConnect(prof.id, prof.fullName)}
                        disabled={!!inProgress}
                      >
                        {inProgress === 'connecting' ? 'Validando...' : 'Conectar PayPal'}
                      </button>
                    </div>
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

export default ProfessionalPaypalPanel;
