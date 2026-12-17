/**
 * MarketplaceSplitToggle
 *
 * Toggle del owner para activar/desactivar el reparto de cobros split entre owner y profesionales.
 * LF-7 Q4=A (2026-05-16): antes el flag solo se podía setear por SQL — modelo Laura requiere UI.
 *
 * Estados:
 *  - true  → split activo (modelo Laura: seña al dueño + resto al profesional asignado)
 *  - false → split apagado (todo al dueño)
 *  - null  → "usar default global" (raramente útil para el owner)
 *
 * Para simplificar UX V1.0 usamos un toggle binario que mapea: ON=true, OFF=false (sin opción "null/default").
 * El backend acepta null pero la UI no lo expone.
 */
import React, { useEffect, useState, useCallback } from 'react';
import {
  getMarketplaceSplitEnabled,
  updateMarketplaceSplitEnabled,
} from '../../services/api/paymentAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';

export const MarketplaceSplitToggle = ({ companyId }) => {
  const [enabled, setEnabled] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  const load = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    try {
      const data = await getMarketplaceSplitEnabled(companyId);
      // Null o false → toggle off. True → toggle on.
      setEnabled(Boolean(data?.marketplaceSplitEnabled));
    } catch (err) {
      logger.error('Error loading marketplaceSplitEnabled', err);
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => {
    load();
  }, [load]);

  const handleToggle = async () => {
    const next = !enabled;
    setSaving(true);
    try {
      await updateMarketplaceSplitEnabled(companyId, next);
      setEnabled(next);
      showToast(
        next
          ? 'Reparto activado: la seña va a tu cuenta y el resto al profesional asignado.'
          : 'Reparto desactivado: todos los pagos van a tu cuenta.',
        'success'
      );
    } catch (err) {
      logger.error('Error updating marketplaceSplitEnabled', err);
      showToast('No pudimos guardar el cambio. Intentá de nuevo.', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return <p style={{ fontSize: 13, color: '#6b7280', margin: '12px 0' }}>Cargando reparto...</p>;
  }

  return (
    <div
      style={{
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: 12,
        padding: '12px 16px',
        marginTop: 8,
        marginBottom: 12,
        background: '#f9fafb',
        border: '1px solid #e5e7eb',
        borderRadius: 8,
        flexWrap: 'wrap',
      }}
    >
      <div style={{ flex: 1, minWidth: 200 }}>
        <p style={{ margin: 0, fontSize: 14, fontWeight: 500, color: '#111827' }}>
          {enabled ? 'Reparto activo' : 'Reparto apagado'}
        </p>
        <p style={{ margin: '2px 0 0 0', fontSize: 12, color: '#6b7280' }}>
          {enabled
            ? 'Seña → tu cuenta. Resto → cuenta del profesional asignado.'
            : 'Todos los cobros van a tu cuenta de la empresa.'}
        </p>
      </div>
      <button
        type="button"
        onClick={handleToggle}
        disabled={saving}
        style={{
          minHeight: 36,
          padding: '8px 16px',
          fontSize: 13,
          fontWeight: 500,
          borderRadius: 6,
          border: 'none',
          cursor: saving ? 'not-allowed' : 'pointer',
          background: enabled ? '#fee2e2' : '#dcfce7',
          color: enabled ? '#b91c1c' : '#065f46',
          opacity: saving ? 0.5 : 1,
        }}
        aria-label={enabled ? 'Apagar reparto' : 'Activar reparto'}
      >
        {saving ? 'Guardando...' : enabled ? 'Apagar reparto' : 'Activar reparto'}
      </button>
    </div>
  );
};

export default MarketplaceSplitToggle;
