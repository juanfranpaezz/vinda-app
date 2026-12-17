import React, { useState } from 'react';
import { showToast } from '../../../utils/showToast';
import { addGhostBlock, removeGhostBlock } from '../../../services/api/coordinationAPI';

const GhostBlockEditor = ({ sessionId, blocks, sessionRange, onChanged, readOnly }) => {
  const [date, setDate] = useState('');
  const [startTime, setStartTime] = useState('09:00');
  const [endTime, setEndTime] = useState('10:00');
  const [busy, setBusy] = useState(false);

  const handleAdd = async (e) => {
    e.preventDefault();
    if (!date || !startTime || !endTime) {
      showToast('Completá fecha y horarios', 'error');
      return;
    }
    setBusy(true);
    try {
      await addGhostBlock(sessionId, {
        date,
        startTime: startTime.length === 5 ? `${startTime}:00` : startTime,
        endTime: endTime.length === 5 ? `${endTime}:00` : endTime,
      });
      showToast('Bloque agregado', 'success');
      onChanged?.();
    } catch (err) {
      showToast(err.message || 'No se pudo agregar', 'error');
    } finally {
      setBusy(false);
    }
  };

  const handleRemove = async (blockId) => {
    setBusy(true);
    try {
      await removeGhostBlock(sessionId, blockId);
      showToast('Bloque eliminado', 'success');
      onChanged?.();
    } catch (err) {
      showToast(err.message || 'No se pudo eliminar', 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="coord-ghost">
      <p className="coord-help">
        Los bloques extra marcan ocupación solo para esta coordinación (no se guardan en tu agenda personal).
      </p>
      {!readOnly && (
        <form className="coord-ghost-form" onSubmit={handleAdd}>
          <input
            type="date"
            value={date}
            min={sessionRange?.start}
            max={sessionRange?.end}
            onChange={(e) => setDate(e.target.value)}
            aria-label="Fecha del bloque"
          />
          <input type="time" value={startTime} onChange={(e) => setStartTime(e.target.value)} />
          <span className="coord-ghost-sep">a</span>
          <input type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)} />
          <button type="submit" className="coord-btn coord-btn--secondary" disabled={busy}>
            Agregar
          </button>
        </form>
      )}
      <ul className="coord-ghost-list">
        {!blocks?.length ? (
          <li className="coord-empty">No tenés bloques extra en esta sesión.</li>
        ) : (
          blocks.map((b) => (
            <li key={b.id} className="coord-ghost-item">
              <span>
                {b.date} · {String(b.startTime).slice(0, 5)}–{String(b.endTime).slice(0, 5)}
              </span>
              {!readOnly && (
                <button
                  type="button"
                  className="coord-btn coord-btn--ghost"
                  disabled={busy}
                  onClick={() => handleRemove(b.id)}
                >
                  Quitar
                </button>
              )}
            </li>
          ))
        )}
      </ul>
    </div>
  );
};

export default GhostBlockEditor;
