import React from 'react';

const MAX = 7;

/**
 * Selección de amigos para invitar (máx. 7). `friends` = filas de getFriends().
 */
const ParticipantPicker = ({ friends, selectedIds, onChange, disabled }) => {
  const set = new Set(selectedIds || []);

  const toggle = (friendUserId) => {
    if (disabled) return;
    const next = new Set(set);
    if (next.has(friendUserId)) {
      next.delete(friendUserId);
    } else {
      if (next.size >= MAX) return;
      next.add(friendUserId);
    }
    onChange(Array.from(next));
  };

  if (!friends?.length) {
    return <p className="coord-empty">Agregá amigos primero en Mis amigos.</p>;
  }

  return (
    <ul className="coord-picker-list">
      {friends.map((f) => {
        const checked = set.has(f.friendUserId);
        const atCap = !checked && set.size >= MAX;
        return (
          <li key={f.friendshipId} className="coord-picker-row">
            <label className={atCap ? 'coord-picker-label coord-picker-label--disabled' : 'coord-picker-label'}>
              <input
                type="checkbox"
                checked={checked}
                disabled={disabled || atCap}
                onChange={() => toggle(f.friendUserId)}
              />
              <span>
                <strong>{f.friendName}</strong>
                <span className="coord-picker-meta">{f.friendEmail}</span>
              </span>
            </label>
          </li>
        );
      })}
      <li className="coord-picker-hint">Máximo {MAX} amigos por sesión (8 personas con vos).</li>
    </ul>
  );
};

export default ParticipantPicker;
