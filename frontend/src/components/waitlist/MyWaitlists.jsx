import React, { useEffect, useState, useCallback } from 'react';
import { waitlistAPI } from '../../services/api/waitlistAPI';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import C from '../../constants/colors';
import './MyWaitlists.css';

function typeLabel(type) {
  return type === 'CANCELLATION' ? 'Adelantar turno' : 'Nuevos turnos';
}

const OFFER_TIMEOUT_HOURS = 24; // debe coincidir con backend (WaitlistServiceImpl)
const OFFER_TIMEOUT_MS = OFFER_TIMEOUT_HOURS * 60 * 60 * 1000;

function offerBadge(w) {
  if (!w.notifiedAt) return null;
  const expires = new Date(new Date(w.notifiedAt).getTime() + OFFER_TIMEOUT_MS);
  const now = new Date();
  const minsLeft = Math.max(0, Math.round((expires - now) / 60000));
  if (minsLeft <= 0) return ' Oferta expirada';
  const hoursLeft = Math.floor(minsLeft / 60);
  const mins = minsLeft % 60;
  const timeStr = hoursLeft > 0 ? `${hoursLeft}h ${mins}min` : `${minsLeft} min`;
  return ` Turno ofrecido — ${timeStr} restantes`;
}

/**
 * Lista de waitlists activas del usuario autenticado.
 * Incluye acciones de aceptar / rechazar cuando hay una oferta activa,
 * y cancelar la inscripción en cualquier momento.
 */
const MyWaitlists = () => {
  const [waitlists, setWaitlists] = useState([]);
  const [loading,   setLoading]   = useState(true);
  const [acting,    setActing]    = useState(null); // id de la entrada en proceso

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await waitlistAPI.myWaitlists();
      setWaitlists(data ?? []);
    } catch {
      showToast('Error cargando lista de espera', 'error');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const handleAccept = async (id) => {
    setActing(id);
    try {
      await waitlistAPI.accept(id);
      showToast('¡Turno aceptado! Revisá tus turnos para confirmar.', 'success');
      load();
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al aceptar el turno', 'error');
    } finally {
      setActing(null);
    }
  };

  const handleReject = async (id) => {
    setActing(id);
    try {
      await waitlistAPI.reject(id);
      showToast('Turno rechazado. Te avisamos si hay otro disponible.', 'success');
      load();
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al rechazar el turno', 'error');
    } finally {
      setActing(null);
    }
  };

  const handleCancel = async (id) => {
    if (!await showConfirm('¿Cancelar tu inscripción en esta lista de espera?', { title: 'Cancelar inscripción', confirmText: 'Cancelar inscripción', danger: true })) return;
    setActing(id);
    try {
      await waitlistAPI.cancel(id);
      showToast('Inscripción cancelada.', 'success');
      load();
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al cancelar', 'error');
    } finally {
      setActing(null);
    }
  };

  if (loading) {
    return (
      <div className="mwl-loading">
        <LoadingSpinnerBlock minHeight="200px" />
      </div>
    );
  }

  if (waitlists.length === 0) {
    return (
      <div className="mwl-empty">
        <div className="mwl-empty__icon"></div>
        <div className="mwl-empty__title">Sin listas de espera activas</div>
        <div className="mwl-empty__sub">
          Cuando te anotes en una lista de espera, aparecerá aquí
        </div>
      </div>
    );
  }

  return (
    <div className="mwl-list">
      {waitlists.map((w) => {
        const hasOffer = !!w.notifiedAt;
        const badge    = offerBadge(w);
        const busy     = acting === w.id;
        const typeBadgeBg    = w.waitlistType === 'CANCELLATION' ? C.amberBg : C.greenBg;
        const typeBadgeColor = w.waitlistType === 'CANCELLATION' ? C.amber   : C.green;

        return (
          <div
            key={w.id}
            className="mwl-card"
            style={{
              background: hasOffer ? C.blueBg : C.white,
              border: `1.5px solid ${hasOffer ? C.blue : C.g200}`,
            }}
          >
            {/* Oferta activa */}
            {hasOffer && badge && (
              <div className="mwl-offer-badge" style={{ background: C.blue, color: C.white }}>
                {badge}
              </div>
            )}

            {/* Info principal */}
            <div className="mwl-card-header">
              <div>
                <div className="mwl-card-name">{w.serviceName}</div>
                <div className="mwl-card-meta">
                  {w.companyName}
                  {w.professionalName && ` · ${w.professionalName}`}
                </div>
              </div>
              <span className="mwl-type-badge" style={{ background: typeBadgeBg, color: typeBadgeColor }}>
                {typeLabel(w.waitlistType)}
              </span>
            </div>

            {/* Acciones de oferta */}
            {hasOffer && (
              <div className="mwl-offer-actions">
                <button
                  onClick={() => handleAccept(w.id)}
                  disabled={busy}
                  className="mwl-btn-accept"
                  style={{ background: busy ? C.g300 : C.green, color: busy ? C.g500 : C.white }}
                >
                   Aceptar turno
                </button>
                <button
                  onClick={() => handleReject(w.id)}
                  disabled={busy}
                  className="mwl-btn-reject"
                  style={{ background: C.white, color: C.red, border: `1px solid ${C.red}` }}
                >
                   Rechazar
                </button>
              </div>
            )}

            {/* Cancelar inscripción */}
            {!hasOffer && (
              <div className="mwl-cancel-row">
                <button onClick={() => handleCancel(w.id)} disabled={busy} className="mwl-btn-cancel">
                  {busy ? 'Cancelando…' : 'Cancelar inscripción'}
                </button>
              </div>
            )}
          </div>
        );
      })}
    </div>
  );
};

export default MyWaitlists;
