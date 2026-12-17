import React, { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import {
  getCoordinationSession,
  getCoordinationOverlay,
  listProposals,
  joinCoordinationSession,
  declineCoordinationSession,
  cancelCoordinationSession,
  createProposal,
} from '../../services/api/coordinationAPI';
import OverlayGrid from '../../components/client/coordination/OverlayGrid';
import GhostBlockEditor from '../../components/client/coordination/GhostBlockEditor';
import ProposalCard from '../../components/client/coordination/ProposalCard';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import { getCoordinationStatusLabel, getParticipantStatusLabel } from '../../utils/statusLabels';
import './CoordinationPages.css';

const fmt = (t) => (t ? String(t).slice(0, 5) : '');

const CoordinationSessionPage = () => {
  const { sessionId } = useParams();
  const { user } = useAuth();
  const uid = user?.id;

  const [session, setSession] = useState(null);
  const [overlay, setOverlay] = useState(null);
  const [proposals, setProposals] = useState([]);
  const [loading, setLoading] = useState(true);
  const [tab, setTab] = useState('overlay');

  const [propModal, setPropModal] = useState(null);
  const [propMsg, setPropMsg] = useState('');
  const [propBusy, setPropBusy] = useState(false);

  const refreshOverlay = useCallback(
    async (s) => {
      const sid = Number(sessionId);
      const creator = s?.creatorId === uid;
      const part = s?.participants?.find((p) => p.userId === uid);
      const can = creator || part?.status === 'JOINED';
      if (!can || s?.status !== 'OPEN') {
        setOverlay(null);
        return;
      }
      try {
        const o = await getCoordinationOverlay(sid);
        setOverlay(o);
      } catch (e) {
        setOverlay(null);
        if (e.status !== 400) logger.warn('Error cargando overlay de coordinación', e);
      }
    },
    [sessionId, uid]
  );

  const refreshSession = useCallback(async () => {
    const s = await getCoordinationSession(sessionId, true);
    setSession(s);
    await refreshOverlay(s);
    return s;
  }, [sessionId, refreshOverlay]);

  const refreshProposals = useCallback(async () => {
    try {
      const p = await listProposals(sessionId);
      setProposals(Array.isArray(p) ? p : []);
    } catch {
      setProposals([]);
    }
  }, [sessionId]);

  const loadAll = useCallback(async () => {
    setLoading(true);
    try {
      const s = await getCoordinationSession(sessionId, true);
      setSession(s);
      await Promise.all([refreshOverlay(s), refreshProposals()]);
    } catch (e) {
      showToast(e.message || 'No se pudo cargar la sesión', 'error');
      setSession(null);
    } finally {
      setLoading(false);
    }
  }, [sessionId, refreshOverlay, refreshProposals]);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const myParticipant = session?.participants?.find((p) => p.userId === uid);
  const isCreator = session && uid === session.creatorId;
  const sessionOpen = session?.status === 'OPEN';
  const canSeeOverlay = isCreator || myParticipant?.status === 'JOINED';

  useEffect(() => {
    if (tab === 'ghosts' && sessionId) {
      refreshSession();
    }
  }, [tab, sessionId, refreshSession]);

  const onJoin = async () => {
    try {
      await joinCoordinationSession(sessionId);
      showToast('Te uniste a la sesión', 'success');
      loadAll();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    }
  };

  const onDecline = async () => {
    if (!(await showConfirm('¿Rechazar la invitación?', { title: 'Confirmar' }))) return;
    try {
      await declineCoordinationSession(sessionId);
      showToast('Invitación rechazada', 'success');
      refreshSession();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    }
  };

  const onCancel = async () => {
    if (!(await showConfirm('¿Cancelar la sesión para todos?', { title: 'Cancelar', danger: true }))) return;
    try {
      await cancelCoordinationSession(sessionId);
      showToast('Sesión cancelada', 'success');
      refreshSession();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    }
  };

  const openPropose = (slot) => {
    if (!sessionOpen) return;
    setPropMsg('');
    setPropModal({
      date: slot.date,
      startTime: slot.startTime,
      endTime: slot.endTime,
      warnFlexible: slot.status === 'FLEXIBLE',
      conflicts: slot.conflicts,
    });
  };

  const submitProposal = async (e) => {
    e.preventDefault();
    if (!propModal) return;
    setPropBusy(true);
    try {
      await createProposal(sessionId, {
        date: propModal.date,
        startTime: typeof propModal.startTime === 'string' && propModal.startTime.length === 5
          ? `${propModal.startTime}:00`
          : propModal.startTime,
        endTime:
          typeof propModal.endTime === 'string' && propModal.endTime.length === 5
            ? `${propModal.endTime}:00`
            : propModal.endTime,
        message: propMsg.trim() || undefined,
      });
      showToast('Propuesta enviada', 'success');
      setPropModal(null);
      refreshProposals();
    } catch (err) {
      showToast(err.message || 'Ocurrió un error', 'error');
    } finally {
      setPropBusy(false);
    }
  };

  if (loading && !session) {
    return <LoadingSpinnerBlock />;
  }

  if (!session) {
    return (
      <div className="coord-page">
        <p className="coord-empty">Sesión no encontrada.</p>
        <Link to="/client/coordination">Volver</Link>
      </div>
    );
  }

  return (
    <div className="coord-page">
      <nav className="coord-breadcrumb">
        <Link to="/client/coordination">Coordinación</Link>
        <span> / </span>
        <span>{session.title || `Sesión #${session.id}`}</span>
      </nav>

      <header className="coord-header">
        <div>
          <h1 className="coord-title">{session.title || 'Coordinar horarios'}</h1>
          <p className="coord-sub">
            {session.dateRangeStart} → {session.dateRangeEnd} · Estado: <strong>{getCoordinationStatusLabel(session.status)}</strong>
          </p>
        </div>
        <div className="coord-header-actions">
          {isCreator && sessionOpen && (
            <button type="button" className="coord-btn coord-btn--danger" onClick={onCancel}>
              Cancelar sesión
            </button>
          )}
        </div>
      </header>

      {myParticipant?.status === 'INVITED' && sessionOpen && (
        <div className="coord-banner">
          <span>Te invitaron a esta coordinación.</span>
          <button type="button" className="coord-btn coord-btn--primary" onClick={onJoin}>
            Unirme
          </button>
          <button type="button" className="coord-btn coord-btn--ghost" onClick={onDecline}>
            Rechazar
          </button>
        </div>
      )}

      <section className="coord-section">
        <h2>Participantes</h2>
        <ul className="coord-participants">
          <li>
            <strong>{session.creatorName}</strong> (organizador)
          </li>
          {(session.participants || []).map((p) => (
            <li key={p.userId}>
              {p.userName} — {getParticipantStatusLabel(p.status)}
            </li>
          ))}
        </ul>
      </section>

      <div className="coord-tabs">
        <button type="button" className={tab === 'overlay' ? 'active' : ''} onClick={() => setTab('overlay')}>
          Superposición
        </button>
        <button type="button" className={tab === 'ghosts' ? 'active' : ''} onClick={() => setTab('ghosts')}>
          Bloques extra
        </button>
        <button type="button" className={tab === 'proposals' ? 'active' : ''} onClick={() => setTab('proposals')}>
          Propuestas
        </button>
      </div>

      {tab === 'overlay' && (
        <section className="coord-section">
          {!sessionOpen ? (
            <p className="coord-muted">La sesión no está abierta; la superposición no aplica.</p>
          ) : !canSeeOverlay ? (
            <p className="coord-muted">Unite a la sesión para ver la superposición de agendas.</p>
          ) : (
            <OverlayGrid
              overlay={overlay}
              readOnly={!sessionOpen}
              onProposeSlot={(slot) => {
                if (slot.status === 'BUSY') {
                  showToast('Este horario esta ocupado (fijo) para alguien.', 'error');
                  return;
                }
                openPropose(slot);
              }}
            />
          )}
        </section>
      )}

      {tab === 'ghosts' && (
        <section className="coord-section">
          <GhostBlockEditor
            sessionId={sessionId}
            blocks={session.myGhostBlocks || []}
            sessionRange={{ start: session.dateRangeStart, end: session.dateRangeEnd }}
            readOnly={!sessionOpen}
            onChanged={refreshSession}
          />
        </section>
      )}

      {tab === 'proposals' && (
        <section className="coord-section">
          {!proposals.length ? (
            <p className="coord-empty">Todavía no hay propuestas.</p>
          ) : (
            proposals.map((p) => (
              <ProposalCard
                key={p.id}
                proposal={p}
                currentUserId={uid}
                sessionOpen={sessionOpen}
                dateRangeStart={session.dateRangeStart}
                dateRangeEnd={session.dateRangeEnd}
                onChanged={() => {
                  refreshProposals();
                  refreshSession();
                }}
              />
            ))
          )}
        </section>
      )}

      {propModal && (
        <div className="coord-modal-backdrop" role="presentation" onClick={() => !propBusy && setPropModal(null)}>
          <div className="coord-modal" role="dialog" onClick={(ev) => ev.stopPropagation()}>
            <h2>Proponer horario</h2>
            {propModal.warnFlexible && (
              <p className="coord-warn">
                Algunos tienen conflicto flexible. Podes proponer igual.
                {(propModal.conflicts || []).length > 0 && (
                  <span> ({(propModal.conflicts || []).map((c) => `u${c.userId}`).join(', ')})</span>
                )}
              </p>
            )}
            <p>
              {propModal.date} {fmt(propModal.startTime)} – {fmt(propModal.endTime)}
            </p>
            <form onSubmit={submitProposal}>
              <label className="coord-field">
                Mensaje (opcional)
                <input value={propMsg} onChange={(e) => setPropMsg(e.target.value)} maxLength={500} />
              </label>
              <div className="coord-modal-actions">
                <button type="button" className="coord-btn coord-btn--ghost" disabled={propBusy} onClick={() => setPropModal(null)}>
                  Cerrar
                </button>
                <button type="submit" className="coord-btn coord-btn--primary" disabled={propBusy}>
                  Enviar propuesta
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default CoordinationSessionPage;
