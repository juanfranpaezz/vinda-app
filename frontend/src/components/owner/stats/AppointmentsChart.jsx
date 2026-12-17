import React from 'react';
import {
  ResponsiveContainer, LineChart, Line, XAxis, YAxis,
  CartesianGrid, Tooltip,
} from 'recharts';
import './AppointmentsChart.css';

export default function AppointmentsChart({ data }) {
  if (!data || data.length === 0) {
    return <p className="ac-empty">Sin datos para mostrar</p>;
  }

  const formatted = data.map((d) => ({
    ...d,
    label: new Date(d.date + 'T00:00').toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit' }),
  }));

  return (
    <div className="ac-wrapper">
      <h3 className="ac-title">
        Turnos por día
      </h3>
      <ResponsiveContainer width="100%" height={280}>
        <LineChart data={formatted} margin={{ top: 5, right: 20, bottom: 5, left: 0 }}>
          <CartesianGrid strokeDasharray="3 3" stroke="#e5e5e5" />
          <XAxis dataKey="label" tick={{ fontSize: 11 }} />
          <YAxis allowDecimals={false} tick={{ fontSize: 11 }} />
          <Tooltip />
          <Line type="monotone" dataKey="count" stroke="#0f3a5a" strokeWidth={2}
                dot={{ r: 3 }} activeDot={{ r: 5 }} name="Turnos" />
        </LineChart>
      </ResponsiveContainer>
    </div>
  );
}
