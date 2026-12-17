import React from 'react';
import C from '../../../constants/colors';
import './StatCard.css';

export default function StatCard({ title, value, delta, format = 'number' }) {
  const fmt = (v) => {
    if (format === 'currency') return `$${Number(v).toLocaleString('es-AR', { minimumFractionDigits: 0 })}`;
    if (format === 'percent') return `${v}%`;
    return Number(v).toLocaleString('es-AR');
  };

  const deltaColor = delta > 0 ? C.green : delta < 0 ? C.red : C.gray500;
  const deltaBg = delta > 0 ? C.greenBg : delta < 0 ? C.redBg : C.gray100;
  const deltaSign = delta > 0 ? '+' : '';

  return (
    <div className="stat-card">
      <div className="stat-card__title">{title}</div>
      <div className="stat-card__value">
        {fmt(value)}
      </div>
      {delta != null && (
        <span
          className="stat-card__delta"
          style={{ color: deltaColor, background: deltaBg }}
        >
          {deltaSign}{delta}%
        </span>
      )}
    </div>
  );
}
