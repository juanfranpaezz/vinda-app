import React from 'react';

const PERIODS = [
  { value: 'TODAY', label: 'Hoy' },
  { value: 'THIS_WEEK', label: 'Esta semana' },
  { value: 'THIS_MONTH', label: 'Este mes' },
  { value: 'LAST_3_MONTHS', label: 'Últimos 3 meses' },
];

export default function PeriodSelector({ value, onChange }) {
  return (
    <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
      {PERIODS.map((p) => (
        <button
          key={p.value}
          onClick={() => onChange(p.value)}
          style={{
            padding: '6px 14px', borderRadius: 99, border: '1px solid #d4d4d4',
            background: value === p.value ? '#0a0a0a' : '#fff',
            color: value === p.value ? '#fff' : '#404040',
            fontSize: 13, fontWeight: 500, cursor: 'pointer',
            transition: 'all .15s',
          }}
        >
          {p.label}
        </button>
      ))}
    </div>
  );
}
