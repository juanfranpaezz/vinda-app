import React, { useState, useEffect, useCallback } from 'react';
import { professionalAPI } from '../../services/api/professionalAPI';
import { showToast } from '../../utils/showToast';

/**
 * QuickBlockPanel — Panel de bloqueos rápidos de agenda para profesionales.
 *
 * Permite bloquear un rango horario en una fecha específica sin pasar por el
 * flujo de ausencias (que requiere aprobación del owner).
 *
 * Props:
 *   companyId: Long  — empresa activa del profesional
 */
const QuickBlockPanel = ({ companyId }) => {
  const [blocks, setBlocks] = useState([]);
  const [loading, setLoading] = useState(false);
  const [showForm, setShowForm] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [deletingId, setDeletingId] = useState(null);

  // Form state
  const today = new Date().toISOString().split('T')[0];
  const [form, setForm] = useState({
    date: today,
    startTime: '12:00',
    endTime: '13:00',
    reason: '',
  });
  const [formError, setFormError] = useState('');

  const loadBlocks = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    try {
      const data = await professionalAPI.listQuickBlocks(companyId);
      // Filter to only upcoming/today blocks (not past ones)
      const now = new Date();
      const filtered = (data || []).filter(b => {
        const blockDate = new Date(b.date + 'T23:59:59');
        return blockDate >= now || b.date === today;
      });
      setBlocks(filtered);
    } catch {
      // Silently ignore — not critical for briefing view
    } finally {
      setLoading(false);
    }
  }, [companyId, today]);

  useEffect(() => {
    loadBlocks();
  }, [loadBlocks]);

  const handleFormChange = (field, value) => {
    setForm(prev => ({ ...prev, [field]: value }));
    setFormError('');
  };

  const handleSubmit = async () => {
    setFormError('');
    if (!form.date || !form.startTime || !form.endTime) {
      setFormError('Completá fecha y horarios');
      return;
    }
    if (form.endTime <= form.startTime) {
      setFormError('La hora de fin debe ser posterior a la hora de inicio');
      return;
    }

    setSubmitting(true);
    try {
      await professionalAPI.createQuickBlock({
        date: form.date,
        startTime: form.startTime + ':00',
        endTime: form.endTime + ':00',
        reason: form.reason || null,
        companyId,
      });
      showToast('Bloqueo creado correctamente', 'success');
      setShowForm(false);
      setForm({ date: today, startTime: '12:00', endTime: '13:00', reason: '' });
      loadBlocks();
    } catch (err) {
      setFormError(err.message || 'No se pudo crear el bloqueo');
    } finally {
      setSubmitting(false);
    }
  };

  const handleCancel = async (blockId) => {
    setDeletingId(blockId);
    try {
      await professionalAPI.cancelQuickBlock(blockId, companyId);
      showToast('Bloqueo eliminado', 'success');
      setBlocks(prev => prev.filter(b => b.id !== blockId));
    } catch (err) {
      showToast(err.message || 'No se pudo eliminar el bloqueo', 'error');
    } finally {
      setDeletingId(null);
    }
  };

  return (
    <div style={styles.container}>
      <div style={styles.header}>
        <div>
          <div style={styles.title}>Bloqueos de agenda</div>
          <div style={styles.subtitle}>
            Bloqueá horarios para que los clientes no puedan reservar
          </div>
        </div>
        <button
          onClick={() => setShowForm(v => !v)}
          style={showForm ? styles.cancelFormBtn : styles.addBtn}
          aria-label={showForm ? 'Cerrar formulario' : 'Agregar bloqueo'}
        >
          {showForm ? 'Cancelar' : '+ Bloquear horario'}
        </button>
      </div>

      {showForm && (
        <div style={styles.form}>
          <div style={styles.formRow}>
            <div style={styles.field}>
              <label style={styles.label}>Fecha</label>
              <input
                type="date"
                value={form.date}
                min={today}
                onChange={e => handleFormChange('date', e.target.value)}
                style={styles.input}
              />
            </div>
            <div style={styles.field}>
              <label style={styles.label}>Desde</label>
              <input
                type="time"
                value={form.startTime}
                onChange={e => handleFormChange('startTime', e.target.value)}
                style={styles.input}
              />
            </div>
            <div style={styles.field}>
              <label style={styles.label}>Hasta</label>
              <input
                type="time"
                value={form.endTime}
                onChange={e => handleFormChange('endTime', e.target.value)}
                style={styles.input}
              />
            </div>
          </div>
          <div style={styles.field}>
            <label style={styles.label}>Motivo (opcional)</label>
            <input
              type="text"
              value={form.reason}
              onChange={e => handleFormChange('reason', e.target.value)}
              placeholder="Ej: Almuerzo, Trámite personal..."
              style={styles.input}
              maxLength={200}
            />
          </div>
          {formError && <div style={styles.error}>{formError}</div>}
          <button
            onClick={handleSubmit}
            disabled={submitting}
            style={submitting ? { ...styles.submitBtn, opacity: 0.6, cursor: 'not-allowed' } : styles.submitBtn}
          >
            {submitting ? 'Creando...' : 'Confirmar bloqueo'}
          </button>
        </div>
      )}

      {!loading && blocks.length > 0 && (
        <div style={styles.list}>
          {blocks.map(block => (
            <div key={block.id} style={styles.blockRow}>
              <div style={styles.blockInfo}>
                <span style={styles.blockDate}>{formatDate(block.date)}</span>
                <span style={styles.blockTime}>
                  {formatTime(block.startTime)} – {formatTime(block.endTime)}
                </span>
                {block.reason && (
                  <span style={styles.blockReason}>{block.reason}</span>
                )}
              </div>
              <button
                onClick={() => handleCancel(block.id)}
                disabled={deletingId === block.id}
                style={styles.deleteBtn}
                aria-label="Eliminar bloqueo"
              >
                {deletingId === block.id ? '...' : 'Eliminar'}
              </button>
            </div>
          ))}
        </div>
      )}

      {!loading && blocks.length === 0 && !showForm && (
        <div style={styles.empty}>Sin bloqueos activos</div>
      )}
    </div>
  );
};

function formatDate(dateStr) {
  if (!dateStr) return '';
  const d = new Date(dateStr + 'T12:00:00');
  const days = ['Dom', 'Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb'];
  const months = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];
  return `${days[d.getDay()]} ${d.getDate()} ${months[d.getMonth()]}`;
}

function formatTime(t) {
  if (!t) return '';
  const parts = t.split(':');
  return `${parts[0]}:${parts[1]}`;
}

// WAVE-C2 fix CAT05-V023 (audit 2026-04-25): hex hardcoded migrados a design tokens
// Container conserva acento warning-bg (panel "atención") usando --color-warning-bg/border.
// Resto migra a surface/border/text/primary/error tokens semánticos.
const styles = {
  container: {
    marginTop: '1.5rem',
    padding: '1rem',
    background: 'var(--color-warning-bg)',
    border: '1px solid var(--color-warning-border)',
    borderRadius: 'var(--radius-sm)',
  },
  header: {
    display: 'flex',
    alignItems: 'flex-start',
    justifyContent: 'space-between',
    gap: '1rem',
    flexWrap: 'wrap',
  },
  title: { fontSize: '0.85rem', fontWeight: 600, color: 'var(--color-text)' },
  subtitle: { fontSize: '0.75rem', color: 'var(--color-text-tertiary)', marginTop: '0.1rem' },
  addBtn: {
    padding: '0.35rem 0.85rem',
    background: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
    border: 'none',
    borderRadius: 'var(--radius-sm)',
    fontSize: '0.78rem',
    cursor: 'pointer',
    fontWeight: 600,
    flexShrink: 0,
    minHeight: 32,
  },
  cancelFormBtn: {
    padding: '0.35rem 0.85rem',
    background: 'var(--color-bg-elevated)',
    color: 'var(--color-text-secondary)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    fontSize: '0.78rem',
    cursor: 'pointer',
    flexShrink: 0,
    minHeight: 32,
  },
  form: {
    marginTop: '1rem',
    padding: '1rem',
    background: 'var(--color-bg-elevated)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    display: 'flex',
    flexDirection: 'column',
    gap: '0.75rem',
  },
  formRow: { display: 'flex', gap: '0.75rem', flexWrap: 'wrap' },
  field: { display: 'flex', flexDirection: 'column', gap: '0.25rem', flex: 1, minWidth: 100 },
  label: { fontSize: '0.75rem', fontWeight: 600, color: 'var(--color-text-secondary)' },
  input: {
    padding: '0.4rem 0.6rem',
    border: '1px solid var(--color-border-strong)',
    borderRadius: 'var(--radius-sm)',
    fontSize: '0.8rem',
    fontFamily: 'inherit',
    outline: 'none',
    width: '100%',
    boxSizing: 'border-box',
    minHeight: 36,
  },
  error: {
    fontSize: '0.78rem',
    color: 'var(--color-error)',
    background: 'var(--color-error-bg)',
    border: '1px solid var(--color-error-border)',
    borderRadius: 'var(--radius-sm)',
    padding: '0.4rem 0.6rem',
  },
  submitBtn: {
    padding: '0.5rem 1.25rem',
    background: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
    border: 'none',
    borderRadius: 'var(--radius-sm)',
    fontSize: '0.8rem',
    cursor: 'pointer',
    fontWeight: 600,
    alignSelf: 'flex-start',
    minHeight: 36,
  },
  list: { marginTop: '0.75rem', display: 'flex', flexDirection: 'column', gap: '0.4rem' },
  blockRow: {
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: '0.75rem',
    padding: '0.5rem 0.75rem',
    background: 'var(--color-bg-elevated)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
  },
  blockInfo: { display: 'flex', gap: '0.75rem', alignItems: 'center', flexWrap: 'wrap', flex: 1 },
  blockDate: { fontSize: '0.78rem', fontWeight: 600, color: 'var(--color-text)' },
  blockTime: { fontSize: '0.78rem', color: 'var(--color-text-secondary)' },
  blockReason: { fontSize: '0.75rem', color: 'var(--color-text-tertiary)', fontStyle: 'italic' },
  deleteBtn: {
    padding: '0.25rem 0.6rem',
    background: 'var(--color-bg-elevated)',
    color: 'var(--color-error)',
    border: '1px solid var(--color-error-border)',
    borderRadius: 'var(--radius-sm)',
    fontSize: '0.75rem',
    cursor: 'pointer',
    flexShrink: 0,
    minHeight: 28,
  },
  empty: { fontSize: '0.78rem', color: 'var(--color-text-tertiary)', marginTop: '0.5rem' },
};

export default QuickBlockPanel;
