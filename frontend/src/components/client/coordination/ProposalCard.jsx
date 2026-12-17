import React, { useState, useEffect } from 'react';
import { showToast } from '../../../utils/showToast';
import { respondToProposal } from '../../../services/api/coordinationAPI';
import { clientAPI } from '../../../services/api/clientAPI';

const fmt = (t) => (t ? String(t).slice(0, 5) : '');

const PROPOSAL_STATUS_LABELS = {
  PENDING: 'Pendiente',
  ACCEPTED: 'Aceptada',
  REJECTED: 'Rechazada',
  COUNTERED: 'Contraoferta',
  EXPIRED: 'Expirada',
};

/**
 * proposal: GroupProposalViewDTO; sessionStatus OPEN; currentUserId; session range for personal events
 */
const ProposalCard = ({ proposal, currentUserId, sessionOpen, dateRangeStart, dateRangeEnd, onChanged }) => {
  const [flexEvents, setFlexEvents] = useState([]);
  const [showCounter, setShowCounter] = useState(false);
  const [counterDate, setCounterDate] = useState(proposal.date);
  const [counterStart, setCounterStart] = useState(fmt(proposal.startTime));
  const [counterEnd, setCounterEnd] = useState(fmt(proposal.endTime));
  const [counterMsg, setCounterMsg] = useState('');
  const [busy, setBusy] = useState(false);

  const myVoteRow = proposal.responses?.find((r) => r.userId === currentUserId);
  const iMustVote = proposal.responses?.some((r) => r.userId === currentUserId && r.response == null);
  const pending = proposal.status === 'PENDING';

  useEffect(() => {
    if (!dateRangeStart || !dateRangeEnd || !pending) return;
    let cancelled = false;
    (async () => {
      try {
        const list = await clientAPI.listPersonalEvents(dateRangeStart, dateRangeEnd);
        const flex = (Array.isArray(list) ? list : []).filter((e) => e.priority === 'FLEXIBLE');
        if (!cancelled) setFlexEvents(flex);
      } catch {
        if (!cancelled) setFlexEvents([]);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [dateRangeStart, dateRangeEnd, pending]);

  const send = async (body) => {
    setBusy(true);
    try {
      await respondToProposal(proposal.id, body);
      showToast('Respuesta enviada', 'success');
      onChanged?.();
      setShowCounter(false);
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    } finally {
      setBusy(false);
    }
  };

  const onAccept = () => send({ response: 'ACCEPTED' });

  const onReject = () => send({ response: 'REJECTED' });

  const onMoveFlexible = (flexibleEventId) => {
    if (!flexibleEventId) {
      showToast('Elegí un evento flexible', 'error');
      return;
    }
    send({ response: 'MOVE_FLEXIBLE', flexibleEventId: Number(flexibleEventId) });
  };

  const onCounter = (e) => {
    e.preventDefault();
    send({
      response: 'REJECTED',
      counterDate,
      counterStartTime: counterStart.length === 5 ? `${counterStart}:00` : counterStart,
      counterEndTime: counterEnd.length === 5 ? `${counterEnd}:00` : counterEnd,
      message: counterMsg || undefined,
    });
  };

  if (!proposal) return null;

  return (
    <div className="coord-proposal-card">
      <div className="coord-proposal-head">
        <strong>
          {proposal.proposedByName || 'Alguien'} — {proposal.date} {fmt(proposal.startTime)}–{fmt(proposal.endTime)}
        </strong>
        <span className={`coord-badge coord-badge--${proposal.status?.toLowerCase()}`}>{PROPOSAL_STATUS_LABELS[proposal.status] || proposal.status}</span>
      </div>
      {proposal.message && <p className="coord-proposal-msg">{proposal.message}</p>}
      <ul className="coord-votes">
        {(proposal.responses || []).map((r) => (
          <li key={r.userId}>
            {r.userName}: {r.response || 'pendiente'}
          </li>
        ))}
      </ul>
      {sessionOpen && pending && iMustVote && (
        <div className="coord-proposal-actions">
          <button type="button" className="coord-btn coord-btn--primary" disabled={busy} onClick={onAccept}>
            Aceptar
          </button>
          <button type="button" className="coord-btn coord-btn--ghost" disabled={busy} onClick={onReject}>
            Rechazar
          </button>
          {flexEvents.length > 0 && (
            <div className="coord-flex-row">
              <select
                id={`flex-${proposal.id}`}
                className="coord-select"
                defaultValue=""
                disabled={busy}
                aria-label="Evento flexible a mover"
              >
                <option value="">Mover evento flexible…</option>
                {flexEvents.map((ev) => (
                  <option key={ev.id} value={ev.id}>
                    {ev.date} {fmt(ev.startTime)} {ev.title || 'Evento'}
                  </option>
                ))}
              </select>
              <button
                type="button"
                className="coord-btn coord-btn--secondary"
                disabled={busy}
                onClick={() => {
                  const sel = document.getElementById(`flex-${proposal.id}`);
                  onMoveFlexible(sel?.value);
                }}
              >
                Acepto y muevo
              </button>
            </div>
          )}
          <button
            type="button"
            className="coord-btn coord-btn--link"
            disabled={busy}
            onClick={() => setShowCounter((s) => !s)}
          >
            Contrapropuesta
          </button>
          {showCounter && (
            <form className="coord-counter-form" onSubmit={onCounter}>
              <input type="date" value={counterDate} onChange={(e) => setCounterDate(e.target.value)} required />
              <input type="time" value={counterStart} onChange={(e) => setCounterStart(e.target.value)} required />
              <input type="time" value={counterEnd} onChange={(e) => setCounterEnd(e.target.value)} required />
              <input
                type="text"
                placeholder="Mensaje (opcional)"
                value={counterMsg}
                onChange={(e) => setCounterMsg(e.target.value)}
              />
              <button type="submit" className="coord-btn coord-btn--primary" disabled={busy}>
                Enviar contrapropuesta
              </button>
            </form>
          )}
        </div>
      )}
      {myVoteRow?.response && <p className="coord-muted">Tu respuesta: {myVoteRow.response}</p>}
    </div>
  );
};

export default ProposalCard;
