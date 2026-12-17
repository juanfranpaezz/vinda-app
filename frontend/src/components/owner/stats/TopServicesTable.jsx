import React from 'react';
import './TopServicesTable.css';

export default function TopServicesTable({ services }) {
  if (!services || services.length === 0) {
    return <p className="tst-empty">Sin datos de servicios</p>;
  }

  return (
    <div className="tst-card">
      <h3 className="tst-title">
        Top servicios
      </h3>
      <table className="tst-table">
        <thead>
          <tr>
            <th className="tst-th">Servicio</th>
            <th className="tst-th tst-th--right">Turnos</th>
            <th className="tst-th tst-th--right">Ingreso</th>
          </tr>
        </thead>
        <tbody>
          {services.map((s, i) => (
            <tr key={i}>
              <td className="tst-td">{s.serviceName}</td>
              <td className="tst-td tst-td--right">{s.appointmentCount}</td>
              <td className="tst-td tst-td--right">
                ${Number(s.income).toLocaleString('es-AR', { minimumFractionDigits: 0 })}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
