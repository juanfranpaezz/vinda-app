import React from 'react';
import './ProfessionalPerformanceTable.css';

export default function ProfessionalPerformanceTable({ professionals }) {
  if (!professionals || professionals.length === 0) {
    return <p className="ppt-empty">Sin datos de profesionales</p>;
  }

  return (
    <div className="ppt-wrapper">
      <h3 className="ppt-title">Rendimiento por profesional</h3>
      <div className="ppt-scroll">
        <table className="ppt-table">
          <thead>
            <tr>
              <th>Profesional</th>
              <th className="ppt-col-right">Completados</th>
              <th className="ppt-col-right">Cancelados</th>
              <th className="ppt-col-right">No asistió</th>
              <th className="ppt-col-right">Calificación</th>
            </tr>
          </thead>
          <tbody>
            {professionals.map((p, i) => (
              <tr key={i}>
                <td>{p.professionalName}</td>
                <td className="ppt-col-right">{p.completedCount}</td>
                <td className="ppt-col-right">{p.cancelledCount}</td>
                <td className="ppt-col-right">{p.noShowCount}</td>
                <td className="ppt-col-right">
                  {p.avgRating != null ? `${p.avgRating.toFixed(1)} ` : '—'}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}
