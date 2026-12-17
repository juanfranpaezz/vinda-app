import React from 'react';

export default function BranchFilter({ branches, value, onChange }) {
  if (!branches || branches.length <= 1) return null;

  return (
    <select
      value={value ?? ''}
      onChange={(e) => onChange(e.target.value || null)}
      style={{
        padding: '6px 12px', borderRadius: 8, border: '1px solid #d4d4d4',
        fontSize: 13, color: '#404040', background: '#fff', cursor: 'pointer',
      }}
    >
      <option value="">Todas las sucursales</option>
      {branches.map((b) => (
        <option key={b.id} value={b.id}>{b.name}</option>
      ))}
    </select>
  );
}
