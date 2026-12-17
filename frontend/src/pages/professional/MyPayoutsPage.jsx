/**
 * MyPayoutsPage — Dashboard "Mis cobros" del profesional empleado.
 *
 * LF-7 Q4=A (2026-05-16, modelo Laura): el profesional empleado ve qué cobros recibió en su cuenta
 * y qué turnos tienen el resto pendiente de cobro. NO ve el revenue del owner (privacidad).
 *
 * Filtros: rango fecha (from/to). Default: últimos 30 días.
 * KPIs: total cobrado / pendiente / en disputa / cantidad de turnos.
 * Tabla: turnos + cliente + servicio + seña (a quién) + resto (a quién + estado + deadline).
 */
import React, { useEffect, useState, useCallback, useMemo } from 'react';
import { getMyProfessionalPayouts } from '../../services/api/paymentAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';

const STATUS_LABEL = {
  APPROVED: 'Cobrado',
  PENDING: 'Pendiente',
  REJECTED: 'Rechazado',
  EXPIRED: 'Vencido',
  REFUNDED: 'Reembolsado',
  IN_MEDIATION: 'En disputa',
  CHARGED_BACK: 'Contracargo',
  IN_PROCESS: 'En proceso',
};

const STATUS_COLOR = {
  APPROVED: { bg: '#d1fae5', fg: '#065f46' },
  PENDING: { bg: '#fef3c7', fg: '#92400e' },
  REJECTED: { bg: '#fee2e2', fg: '#b91c1c' },
  EXPIRED: { bg: '#f3f4f6', fg: '#6b7280' },
  REFUNDED: { bg: '#fee2e2', fg: '#b91c1c' },
  IN_MEDIATION: { bg: '#fee2e2', fg: '#b91c1c' },
  CHARGED_BACK: { bg: '#fee2e2', fg: '#b91c1c' },
  IN_PROCESS: { bg: '#dbeafe', fg: '#1e40af' },
};

const formatARS = (n) => {
  if (n === null || n === undefined) return '—';
  try {
    return new Intl.NumberFormat('es-AR', {
      style: 'currency',
      currency: 'ARS',
      minimumFractionDigits: 0,
      maximumFractionDigits: 0,
    }).format(Number(n));
  } catch {
    return `$${n}`;
  }
};

const todayIso = () => new Date().toISOString().slice(0, 10);
const isoDaysAgo = (days) => {
  const d = new Date();
  d.setDate(d.getDate() - days);
  return d.toISOString().slice(0, 10);
};

const StatusBadge = ({ status }) => {
  if (!status) {
    return (
      <span style={{
        fontSize: 12, padding: '2px 8px', borderRadius: 9999,
        background: '#f3f4f6', color: '#6b7280',
      }}>
        Sin link
      </span>
    );
  }
  const colors = STATUS_COLOR[status] || { bg: '#f3f4f6', fg: '#6b7280' };
  return (
    <span style={{
      fontSize: 12, padding: '2px 8px', borderRadius: 9999,
      background: colors.bg, color: colors.fg,
    }}>
      {STATUS_LABEL[status] || status}
    </span>
  );
};

const RecipientLabel = ({ recipient }) => {
  if (!recipient) return <span style={{ color: '#9ca3af' }}>—</span>;
  if (recipient === 'PROFESSIONAL') {
    return <strong style={{ color: '#065f46' }}>A tu cuenta</strong>;
  }
  return <span style={{ color: '#6b7280' }}>A la empresa</span>;
};

export default function MyPayoutsPage() {
  const [from, setFrom] = useState(() => isoDaysAgo(30));
  const [to, setTo] = useState(() => todayIso());
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const result = await getMyProfessionalPayouts({ from, to });
      setData(result);
    } catch (err) {
      logger.error('Error loading professional payouts', err);
      setError('No pudimos cargar tus cobros. Intentá de nuevo en unos minutos.');
    } finally {
      setLoading(false);
    }
  }, [from, to]);

  useEffect(() => {
    load();
  }, [load]);

  const rows = useMemo(() => data?.rows || [], [data]);

  return (
    <div style={{ maxWidth: 1200, margin: '0 auto', padding: '24px 16px' }}>
      <h1 style={{ fontSize: 24, fontWeight: 600, color: '#111827', margin: '0 0 8px 0' }}>
        Mis cobros
      </h1>
      <p style={{ fontSize: 14, color: '#6b7280', margin: '0 0 24px 0', lineHeight: 1.5 }}>
        Acá ves los turnos donde sos el profesional asignado, qué cobraste y qué te queda por cobrar.
      </p>

      {/* Filtros */}
      <div style={{ display: 'flex', gap: 12, alignItems: 'flex-end', flexWrap: 'wrap', marginBottom: 24 }}>
        <label style={{ display: 'flex', flexDirection: 'column', fontSize: 13, color: '#374151' }}>
          Desde
          <input
            type="date"
            value={from}
            onChange={(e) => setFrom(e.target.value)}
            style={{
              marginTop: 4, padding: '8px 10px', fontSize: 14,
              border: '1px solid #d1d5db', borderRadius: 6, minHeight: 36,
            }}
          />
        </label>
        <label style={{ display: 'flex', flexDirection: 'column', fontSize: 13, color: '#374151' }}>
          Hasta
          <input
            type="date"
            value={to}
            onChange={(e) => setTo(e.target.value)}
            style={{
              marginTop: 4, padding: '8px 10px', fontSize: 14,
              border: '1px solid #d1d5db', borderRadius: 6, minHeight: 36,
            }}
          />
        </label>
        <button
          type="button"
          onClick={load}
          disabled={loading}
          style={{
            padding: '8px 16px', fontSize: 14, fontWeight: 500,
            background: '#2563eb', color: '#fff', border: 'none',
            borderRadius: 6, cursor: loading ? 'not-allowed' : 'pointer',
            minHeight: 36, opacity: loading ? 0.5 : 1,
          }}
        >
          {loading ? 'Cargando...' : 'Aplicar'}
        </button>
      </div>

      {error && (
        <div style={{
          padding: '12px 16px', marginBottom: 16,
          background: '#fee2e2', color: '#b91c1c', borderRadius: 6, fontSize: 14,
        }}>
          {error}
        </div>
      )}

      {loading && !data ? (
        <LoadingSpinnerBlock minHeight="200px" />
      ) : (
        <>
          {/* KPI Cards */}
          <div style={{
            display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))',
            gap: 12, marginBottom: 24,
          }}>
            <KpiCard
              label="Cobrado en el período"
              value={formatARS(data?.totalCobradoEnPeriodo)}
              count={data?.cantidadTurnosCobrados}
              accent="#065f46"
              bg="#d1fae5"
            />
            <KpiCard
              label="Pendiente de cobrar"
              value={formatARS(data?.totalPendiente)}
              count={data?.cantidadTurnosPendientes}
              accent="#92400e"
              bg="#fef3c7"
            />
            <KpiCard
              label="En disputa o reembolsado"
              value={formatARS(data?.totalEnDisputa)}
              accent="#b91c1c"
              bg="#fee2e2"
            />
          </div>

          {/* Tabla */}
          {rows.length === 0 ? (
            <div style={{
              padding: '40px 16px', textAlign: 'center',
              background: '#f9fafb', borderRadius: 8, color: '#6b7280',
            }}>
              <p style={{ margin: 0, fontSize: 14 }}>
                No hay turnos en este rango. Probá ampliar las fechas.
              </p>
            </div>
          ) : (
            <div style={{ overflowX: 'auto' }}>
              <table style={{
                width: '100%', borderCollapse: 'collapse', fontSize: 13,
                background: '#fff', border: '1px solid #e5e7eb', borderRadius: 8,
              }}>
                <thead style={{ background: '#f9fafb' }}>
                  <tr>
                    <Th>Fecha</Th>
                    <Th>Cliente / Servicio</Th>
                    <Th>Seña</Th>
                    <Th>Seña va a</Th>
                    <Th>Resto</Th>
                    <Th>Resto va a</Th>
                    <Th>Estado resto</Th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((row) => (
                    <tr key={row.appointmentId} style={{ borderTop: '1px solid #e5e7eb' }}>
                      <Td>
                        <div>{row.date}</div>
                        <div style={{ fontSize: 11, color: '#6b7280' }}>
                          {row.startTime}
                        </div>
                      </Td>
                      <Td>
                        <div style={{ fontWeight: 500 }}>{row.clientName || '—'}</div>
                        <div style={{ fontSize: 11, color: '#6b7280' }}>
                          {row.serviceName || '—'}
                        </div>
                      </Td>
                      <Td>
                        <div>{formatARS(row.depositAmount)}</div>
                        <StatusBadge status={row.depositStatus} />
                      </Td>
                      <Td><RecipientLabel recipient={row.depositRecipient} /></Td>
                      <Td>{formatARS(row.remainingAmount)}</Td>
                      <Td><RecipientLabel recipient={row.remainingRecipient} /></Td>
                      <Td>
                        <StatusBadge status={row.remainingStatus} />
                        {row.remainingDeadline && row.remainingStatus !== 'APPROVED' && (
                          <div style={{ fontSize: 11, color: '#6b7280', marginTop: 2 }}>
                            Vence: {new Date(row.remainingDeadline).toLocaleString('es-AR')}
                          </div>
                        )}
                      </Td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </>
      )}
    </div>
  );
}

const KpiCard = ({ label, value, count, accent, bg }) => (
  <div style={{
    padding: '16px', background: bg || '#f9fafb',
    borderRadius: 8, border: '1px solid #e5e7eb',
  }}>
    <p style={{ margin: 0, fontSize: 12, color: '#6b7280', textTransform: 'uppercase', letterSpacing: 0.5 }}>
      {label}
    </p>
    <p style={{ margin: '6px 0 0 0', fontSize: 22, fontWeight: 600, color: accent || '#111827' }}>
      {value}
    </p>
    {count !== undefined && count !== null && (
      <p style={{ margin: '4px 0 0 0', fontSize: 12, color: '#6b7280' }}>
        {count} {count === 1 ? 'turno' : 'turnos'}
      </p>
    )}
  </div>
);

const Th = ({ children }) => (
  <th style={{
    textAlign: 'left', padding: '10px 12px', fontSize: 12,
    fontWeight: 600, color: '#374151', textTransform: 'uppercase', letterSpacing: 0.3,
  }}>{children}</th>
);

const Td = ({ children }) => (
  <td style={{ padding: '10px 12px', color: '#111827', verticalAlign: 'top' }}>{children}</td>
);
