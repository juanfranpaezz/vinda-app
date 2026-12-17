import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Palette, ArrowLeft } from 'lucide-react';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { useCalendarColors } from '../../state/CalendarColorContext';
import { DEFAULT_CALENDAR_COLOR_SETTINGS } from '../../utils/calendarColorPrefs';
import { showToast } from '../../utils/showToast';
import './CalendarColorSettingsPage.css';

const PRESETS = [
  { name: 'Vinda (default)', value: { ...DEFAULT_CALENDAR_COLOR_SETTINGS } },
  {
    name: 'Bosque',
    value: {
      unifyBusiness: false,
      appointment: '#166534',
      fixedClass: '#15803d',
      membership: '#7c3aed',
      personalFixed: '#0f3a5a',
      personalFlexible: '#a8c9e0',
    },
  },
  {
    name: 'Atardecer',
    value: {
      unifyBusiness: false,
      appointment: '#c2410c',
      fixedClass: '#b45309',
      membership: '#be185d',
      personalFixed: '#7c2d12',
      personalFlexible: '#fdba74',
    },
  },
];

export default function CalendarColorSettingsPage() {
  const { settings, loading, updateSettings } = useCalendarColors();
  const [form, setForm] = useState(() => ({ ...DEFAULT_CALENDAR_COLOR_SETTINGS }));
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    setForm({
      unifyBusiness: Boolean(settings.unifyBusiness),
      appointment: settings.appointment,
      fixedClass: settings.fixedClass,
      membership: settings.membership,
      personalFixed: settings.personalFixed,
      personalFlexible: settings.personalFlexible,
    });
  }, [settings]);

  const applyPreset = (preset) => {
    setForm({ ...preset, unifyBusiness: Boolean(preset.unifyBusiness) });
  };

  const handleSave = async () => {
    setSaving(true);
    try {
      await updateSettings({
        unifyBusiness: form.unifyBusiness,
        appointment: form.appointment,
        fixedClass: form.fixedClass,
        membership: form.membership,
        personalFixed: form.personalFixed,
        personalFlexible: form.personalFlexible,
      });
      showToast('Colores guardados', 'success');
    } catch (e) {
      showToast(e?.message || 'No se pudieron guardar los colores', 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="cal-colors-page">
      <div className="cal-colors-head">
        <Link to="/client/agenda" className="cal-colors-back">
          <ArrowLeft size={18} /> Volver al calendario
        </Link>
        <h1 className="cal-colors-title">
          <Palette size={26} aria-hidden /> Colores del calendario
        </h1>
        <p className="cal-colors-sub">
          Elegí un color por tipo de evento. Si activás &quot;Un solo color para turnos de negocio&quot;, turnos, clases fijas y
          membresías usan el mismo color.
        </p>
      </div>

      <Card>
        {loading ? (
          <LoadingSpinnerBlock size="md" minHeight="180px" />
        ) : (
          <>
            <label className="cal-colors-check">
              <input
                type="checkbox"
                checked={form.unifyBusiness}
                onChange={(e) => setForm((f) => ({ ...f, unifyBusiness: e.target.checked }))}
              />
              <span>Un solo color para turnos de negocio (turno, clase fija, membresía)</span>
            </label>

            <div className="cal-colors-grid">
              <ColorRow
                label="Turnos"
                value={form.appointment}
                onChange={(v) => setForm((f) => ({ ...f, appointment: v }))}
                disabled={false}
              />
              <ColorRow
                label="Clases fijas"
                value={form.fixedClass}
                onChange={(v) => setForm((f) => ({ ...f, fixedClass: v }))}
                disabled={form.unifyBusiness}
              />
              <ColorRow
                label="Membresías (créditos)"
                value={form.membership}
                onChange={(v) => setForm((f) => ({ ...f, membership: v }))}
                disabled={form.unifyBusiness}
              />
              <ColorRow
                label="Evento personal fijo"
                value={form.personalFixed}
                onChange={(v) => setForm((f) => ({ ...f, personalFixed: v }))}
              />
              <ColorRow
                label="Evento personal flexible"
                value={form.personalFlexible}
                onChange={(v) => setForm((f) => ({ ...f, personalFlexible: v }))}
              />
            </div>

            <div className="cal-colors-presets">
              <span className="cal-colors-presets-label">Paletas sugeridas:</span>
              {PRESETS.map((p) => (
                <button key={p.name} type="button" className="cal-colors-preset-btn" onClick={() => applyPreset(p.value)}>
                  {p.name}
                </button>
              ))}
            </div>

            <div className="cal-colors-actions">
              <Button onClick={handleSave} disabled={saving}>
                Guardar
              </Button>
            </div>
          </>
        )}
      </Card>
    </div>
  );
}

function ColorRow({ label, value, onChange, disabled }) {
  return (
    <div className={`cal-colors-row ${disabled ? 'cal-colors-row--disabled' : ''}`}>
      <span className="cal-colors-row-label">{label}</span>
      <input
        type="color"
        className="cal-colors-input"
        value={normalizeHexForInput(value)}
        onChange={(e) => onChange(e.target.value)}
        disabled={disabled}
        aria-label={label}
      />
      <code className="cal-colors-hex">{value}</code>
    </div>
  );
}

function normalizeHexForInput(hex) {
  if (!hex || typeof hex !== 'string') return '#0f3a5a';
  if (hex.length === 4) {
    const r = hex[1];
    const g = hex[2];
    const b = hex[3];
    return `#${r}${r}${g}${g}${b}${b}`;
  }
  return hex;
}
