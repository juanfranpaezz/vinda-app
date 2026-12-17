import React from 'react';

const statusClass = (status) => {
  if (status === 'FREE') return 'coord-cell--free';
  if (status === 'FLEXIBLE') return 'coord-cell--flex';
  return 'coord-cell--busy';
};

const formatTime = (t) => (t ? String(t).slice(0, 5) : '');

/**
 * overlay.days: [{ date, slots: [{ startTime, endTime, status, conflicts }] }]
 */
const OverlayGrid = ({ overlay, onProposeSlot, readOnly }) => {
  const days = overlay?.days || [];
  if (!days.length) {
    return <p className="coord-empty">No hay datos de superposición.</p>;
  }

  const rowCount = days[0]?.slots?.length || 0;
  const timeLabels = days[0]?.slots || [];

  return (
    <div className="coord-overlay-wrap">
      <p className="coord-legend">
        <span className="coord-legend-i coord-cell--free" /> Todos libres
        <span className="coord-legend-i coord-cell--flex" /> Alguien flexible
        <span className="coord-legend-i coord-cell--busy" /> Ocupado fijo
      </p>
      <div className="coord-overlay-scroll">
        <table className="coord-overlay-table">
          <thead>
            <tr>
              <th className="coord-th-time" />
              {days.map((d) => (
                <th key={d.date} className="coord-th-day">
                  {d.date}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {Array.from({ length: rowCount }).map((_, ri) => (
              <tr key={ri}>
                <td className="coord-td-time">{formatTime(timeLabels[ri]?.startTime)}</td>
                {days.map((d) => {
                  const slot = d.slots[ri];
                  if (!slot) return <td key={d.date} />;
                  const title =
                    slot.status === 'BUSY'
                      ? (slot.conflicts || []).map((c) => `Usuario ${c.userId} (${c.priority})`).join(', ')
                      : slot.status === 'FLEXIBLE'
                        ? (slot.conflicts || [])
                            .filter((c) => c.priority === 'FLEXIBLE')
                            .map((c) => `Usuario ${c.userId} flexible`)
                            .join(', ')
                        : 'Libre';
                  return (
                    <td key={`${d.date}-${ri}`} className="coord-td-cell">
                      <button
                        type="button"
                        className={`coord-cell ${statusClass(slot.status)}`}
                        title={title}
                        disabled={readOnly || slot.status === 'BUSY'}
                        onClick={() =>
                          onProposeSlot?.({
                            date: d.date,
                            startTime: slot.startTime,
                            endTime: slot.endTime,
                            status: slot.status,
                            conflicts: slot.conflicts,
                          })
                        }
                      >
                        {slot.status === 'FREE' ? 'OK' : slot.status === 'FLEXIBLE' ? '~' : 'X'}
                      </button>
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};

export default OverlayGrid;
