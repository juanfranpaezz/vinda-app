import React from 'react';

/**
 * F2-2: Badge de visibilidad de notas.
 * Muestra al profesional si el dueño puede ver sus notas o no.
 *
 * @param {{ policy: { ownerCanReadNotes: boolean, visibilityLabel: string } }} props
 */
const NoteVisibilityBadge = ({ policy }) => {
  if (!policy) return null;

  const isPrivate = !policy.ownerCanReadNotes;

  const style = {
    display: 'inline-flex',
    alignItems: 'center',
    gap: '0.4rem',
    padding: '0.35rem 0.75rem',
    borderRadius: '6px',
    fontSize: '0.75rem',
    fontWeight: 500,
    marginBottom: '1rem',
    background: isPrivate ? '#e8f5e9' : '#fff3e0',
    color: isPrivate ? '#2e7d32' : '#e65100',
    border: `1px solid ${isPrivate ? '#c8e6c9' : '#ffe0b2'}`,
  };

  return (
    <div style={style}>
      <span>{isPrivate ? '' : ''}</span>
      <span>{policy.visibilityLabel}</span>
    </div>
  );
};

export default NoteVisibilityBadge;
