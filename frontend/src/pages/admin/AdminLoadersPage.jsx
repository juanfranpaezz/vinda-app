import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { Plus, Pencil, Trash2, X, ShieldCheck } from 'lucide-react';
import VindaOrbitLoaderV3 from '../../components/VindaOrbitLoaderV3';
import {
  getAllPresets,
  createPreset,
  updatePreset,
  deletePreset,
} from '../../services/loaderPresetService';
import { getLogoColorFromDOM } from '../../utils/logoColor';
import './AdminLoadersPage.css';

/** Nombres canónicos protegidos (no se pueden eliminar) */
const CANONICAL_NAMES = new Set(['VINDA DEFINITIVO', 'VINDA LOGO NUEVO']);

/** Config base por defecto para un preset nuevo */
const DEFAULT_CONFIG = {
  speed: 2.5,
  strokeV: 56,
  strokeOrbit: 8,
  vAngle: 57,
  dotRadius: 12,
  orbitYOffset: 0,
  orbitScale: 1.0,
  easingMode: 'linear',
  easingIntensity: 100,
  outlineEnabled: true,
  outlineVWidth: 2,
  outlineOrbitWidth: 2,
  // [UX-LOCK] WAVE-C2 fix CAT05-V024 (audit 2026-04-25): default palette para customizer de loader.
  // Hex hardcoded es legítimo aquí — son valores iniciales que el admin puede modificar via color picker.
  backgroundColor: '#ffffff',
  color: '#0f3a5a',
  dotVisible: true,
  floatEnabled: false,
  floatIntensity: 'medium',
  floatSpeed: 'normal',
  floatPattern: 'smooth',
};

const EASING_OPTIONS = [
  'linear', 'easeIn', 'easeOut', 'easeInOut',
  'easeInOutSine', 'easeInOutCubic', 'loaderClassic',
  'backInOut', 'elasticSoft', 'stepPulse',
];

const FLOAT_INTENSITY_OPTIONS = ['subtle', 'medium', 'strong', 'extreme'];
const FLOAT_SPEED_OPTIONS = ['slow', 'normal', 'fast'];
const FLOAT_PATTERN_OPTIONS = ['smooth', 'bounce', 'wave', 'pulse'];

/** Formatea una fecha ISO a string legible en es-AR */
function formatDate(isoDate) {
  if (!isoDate) return '—';
  try {
    return new Date(isoDate).toLocaleDateString('es-AR', {
      day: '2-digit', month: '2-digit', year: 'numeric',
    });
  } catch {
    return '—';
  }
}

// ─── Toggle Component ───────────────────────────────────────────────────────

function Toggle({ checked, onChange, label }) {
  return (
    <label className="admin-loaders__toggle-wrap">
      <span className="admin-loaders__toggle">
        <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} />
        <span className="admin-loaders__toggle-track" />
        <span className="admin-loaders__toggle-thumb" />
      </span>
      <span className="admin-loaders__toggle-label-text">{label}</span>
    </label>
  );
}

// ─── Slider Component ────────────────────────────────────────────────────────

function SliderField({ label, value, min, max, step = 1, onChange }) {
  return (
    <div className="admin-loaders__field-group">
      <label className="admin-loaders__field-label">{label}</label>
      <div className="admin-loaders__slider-wrap">
        <input
          type="range"
          min={min}
          max={max}
          step={step}
          value={value}
          onChange={(e) => onChange(Number(e.target.value))}
        />
        <span className="admin-loaders__slider-value">{value}</span>
      </div>
    </div>
  );
}

// ─── ColorField Component ─────────────────────────────────────────────────────

function ColorField({ label, value, onChange }) {
  return (
    <div className="admin-loaders__field-group">
      <label className="admin-loaders__field-label">{label}</label>
      <div className="admin-loaders__color-wrap">
        <label className="admin-loaders__color-swatch" title={value}>
          <input
            type="color"
            value={value || '#000000'}
            onChange={(e) => onChange(e.target.value)}
          />
        </label>
        <input
          type="text"
          className="admin-loaders__field-input admin-loaders__color-input--flex"
          value={value || ''}
          onChange={(e) => onChange(e.target.value)}
          placeholder="#000000"
        />
      </div>
    </div>
  );
}

// ─── SelectField Component ─────────────────────────────────────────────────────

function SelectField({ label, value, options, onChange }) {
  return (
    <div className="admin-loaders__field-group">
      <label className="admin-loaders__field-label">{label}</label>
      <select
        className="admin-loaders__field-input"
        value={value}
        onChange={(e) => onChange(e.target.value)}
      >
        {options.map((opt) => (
          <option key={opt} value={opt}>{opt}</option>
        ))}
      </select>
    </div>
  );
}

// ─── PresetModal Component ────────────────────────────────────────────────────

function PresetModal({ preset, onClose, onSave }) {
  const isEdit = Boolean(preset?.id);
  const [name, setName] = useState(preset?.name || '');
  const [config, setConfig] = useState({ ...DEFAULT_CONFIG, ...(preset?.config || {}) });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const previewColor = useMemo(() => getLogoColorFromDOM(config.color), [config.color]);

  const setField = useCallback((key, val) => {
    setConfig((prev) => ({ ...prev, [key]: val }));
  }, []);

  const handleSave = async () => {
    if (!name.trim()) {
      setError('El nombre es requerido.');
      return;
    }
    setSaving(true);
    setError('');
    try {
      let result;
      if (isEdit) {
        result = await updatePreset(preset.id, name.trim(), config);
      } else {
        result = await createPreset(name.trim(), config);
      }
      if (!result) {
        setError('Error al guardar el preset. Verificá que el nombre sea único.');
        setSaving(false);
        return;
      }
      onSave(result);
    } catch {
      setError('Error inesperado al guardar.');
      setSaving(false);
    }
  };

  return (
    <div className="admin-loaders__modal-overlay" onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <div className="admin-loaders__modal" role="dialog" aria-labelledby="modal-title">
        {/* Header */}
        <div className="admin-loaders__modal-header">
          <h2 className="admin-loaders__modal-title" id="modal-title">
            {isEdit ? 'Editar Preset' : 'Nuevo Preset'}
          </h2>
          <button type="button" className="admin-loaders__btn-icon" onClick={onClose} aria-label="Cerrar">
            <X size={18} />
          </button>
        </div>

        {/* Body */}
        <div className="admin-loaders__modal-body">
          {/* Form panel */}
          <div className="admin-loaders__form-panel">

            {/* Nombre */}
            <div className="admin-loaders__field-group">
              <label className="admin-loaders__field-label" htmlFor="preset-name">Nombre</label>
              <input
                id="preset-name"
                type="text"
                className="admin-loaders__field-input"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Nombre del preset"
                maxLength={100}
              />
            </div>

            {error && (
              <p className="admin-loaders__field-error" role="alert">{error}</p>
            )}

            {/* Sección: Animación */}
            <p className="admin-loaders__section-title">Animación</p>
            <div className="admin-loaders__field-row">
              <SliderField label="Velocidad" value={config.speed} min={0} max={10} step={0.1} onChange={(v) => setField('speed', v)} />
              <SelectField label="Modo de easing" value={config.easingMode} options={EASING_OPTIONS} onChange={(v) => setField('easingMode', v)} />
            </div>
            <SliderField label="Intensidad de easing" value={config.easingIntensity} min={0} max={100} onChange={(v) => setField('easingIntensity', v)} />

            {/* Sección: Forma */}
            <p className="admin-loaders__section-title">Forma</p>
            <div className="admin-loaders__field-row">
              <SliderField label="Grosor V" value={config.strokeV} min={1} max={120} onChange={(v) => setField('strokeV', v)} />
              <SliderField label="Grosor órbita" value={config.strokeOrbit} min={1} max={60} onChange={(v) => setField('strokeOrbit', v)} />
            </div>
            <div className="admin-loaders__field-row">
              <SliderField label="Ángulo V (°)" value={config.vAngle} min={10} max={120} onChange={(v) => setField('vAngle', v)} />
              <SliderField label="Radio del punto" value={config.dotRadius} min={1} max={60} onChange={(v) => setField('dotRadius', v)} />
            </div>
            <div className="admin-loaders__field-row">
              <SliderField label="Offset vertical órbita" value={config.orbitYOffset} min={-200} max={200} onChange={(v) => setField('orbitYOffset', v)} />
              <SliderField label="Escala órbita" value={config.orbitScale} min={0.3} max={2} step={0.01} onChange={(v) => setField('orbitScale', v)} />
            </div>

            {/* Sección: Contorno */}
            <p className="admin-loaders__section-title">Contorno</p>
            <Toggle label="Habilitar contorno" checked={config.outlineEnabled} onChange={(v) => setField('outlineEnabled', v)} />
            {config.outlineEnabled && (
              <div className="admin-loaders__field-row">
                <SliderField label="Grosor contorno V" value={config.outlineVWidth} min={0} max={20} onChange={(v) => setField('outlineVWidth', v)} />
                <SliderField label="Grosor contorno órbita" value={config.outlineOrbitWidth} min={0} max={20} onChange={(v) => setField('outlineOrbitWidth', v)} />
              </div>
            )}

            {/* Sección: Colores */}
            <p className="admin-loaders__section-title">Colores</p>
            <div className="admin-loaders__field-row">
              <ColorField label="Color principal" value={config.color} onChange={(v) => setField('color', v)} />
              <ColorField label="Color de fondo" value={config.backgroundColor} onChange={(v) => setField('backgroundColor', v)} />
            </div>

            {/* Sección: Punto */}
            <p className="admin-loaders__section-title">Punto</p>
            <Toggle label="Mostrar punto" checked={config.dotVisible} onChange={(v) => setField('dotVisible', v)} />

            {/* Sección: Flotación */}
            <p className="admin-loaders__section-title">Flotación</p>
            <Toggle label="Habilitar flotación" checked={config.floatEnabled} onChange={(v) => setField('floatEnabled', v)} />
            {config.floatEnabled && (
              <div className="admin-loaders__field-row-3">
                <SelectField label="Intensidad" value={config.floatIntensity} options={FLOAT_INTENSITY_OPTIONS} onChange={(v) => setField('floatIntensity', v)} />
                <SelectField label="Velocidad" value={config.floatSpeed} options={FLOAT_SPEED_OPTIONS} onChange={(v) => setField('floatSpeed', v)} />
                <SelectField label="Patrón" value={config.floatPattern} options={FLOAT_PATTERN_OPTIONS} onChange={(v) => setField('floatPattern', v)} />
              </div>
            )}
          </div>

          {/* Preview panel */}
          <div className="admin-loaders__preview-panel">
            <div className="admin-loaders__preview-box">
              <VindaOrbitLoaderV3
                {...config}
                color={previewColor}
                size={130}
              />
            </div>
            <p className="admin-loaders__preview-label">Vista previa en vivo</p>
          </div>
        </div>

        {/* Footer */}
        <div className="admin-loaders__modal-footer">
          <button type="button" className="admin-loaders__btn-secondary" onClick={onClose} disabled={saving}>
            Cancelar
          </button>
          <button type="button" className="admin-loaders__btn-primary" onClick={handleSave} disabled={saving}>
            {saving ? 'Guardando...' : isEdit ? 'Guardar cambios' : 'Crear preset'}
          </button>
        </div>
      </div>
    </div>
  );
}

// ─── DeleteConfirmModal ────────────────────────────────────────────────────────

function DeleteConfirmModal({ presetName, onConfirm, onCancel }) {
  return (
    <div className="admin-loaders__modal-overlay" onClick={(e) => { if (e.target === e.currentTarget) onCancel(); }}>
      <div className="admin-loaders__modal admin-loaders__modal--sm" role="dialog">
        <div className="admin-loaders__modal-header">
          <h2 className="admin-loaders__modal-title">Eliminar preset</h2>
          <button type="button" className="admin-loaders__btn-icon" onClick={onCancel} aria-label="Cerrar">
            <X size={18} />
          </button>
        </div>
        <div className="admin-loaders__modal-body">
          <p className="admin-loaders__modal-body-text">
            ¿Estás seguro de que querés eliminar el preset <strong>"{presetName}"</strong>?
            Esta acción no se puede deshacer.
          </p>
        </div>
        <div className="admin-loaders__modal-footer">
          <button type="button" className="admin-loaders__btn-secondary" onClick={onCancel}>Cancelar</button>
          <button
            type="button"
            className="admin-loaders__btn-primary admin-loaders__btn-danger"
            onClick={onConfirm}
          >
            Eliminar
          </button>
        </div>
      </div>
    </div>
  );
}

// ─── AdminLoadersPage ─────────────────────────────────────────────────────────

export default function AdminLoadersPage() {
  const [presets, setPresets] = useState([]);
  const [loading, setLoading] = useState(true);
  const [modalPreset, setModalPreset] = useState(null); // null = cerrado, {} = nuevo, preset = editar
  const [deleteTarget, setDeleteTarget] = useState(null); // preset a eliminar
  const [deletingId, setDeletingId] = useState(null);

  const loadPresets = useCallback(async () => {
    setLoading(true);
    const data = await getAllPresets();
    setPresets(data);
    setLoading(false);
  }, []);

  useEffect(() => {
    loadPresets();
  }, [loadPresets]);

  const handleSaved = useCallback((_result) => {
    setModalPreset(null);
    loadPresets();
  }, [loadPresets]);

  const handleDeleteConfirmed = useCallback(async () => {
    if (!deleteTarget) return;
    setDeletingId(deleteTarget.id);
    const { ok } = await deletePreset(deleteTarget.id);
    setDeletingId(null);
    setDeleteTarget(null);
    if (ok) {
      setPresets((prev) => prev.filter((p) => p.id !== deleteTarget.id));
    }
  }, [deleteTarget]);

  const previewColor = getLogoColorFromDOM();

  return (
    <div className="admin-loaders">
      {/* Header */}
      <div className="admin-loaders__header">
        <div>
          <h1 className="admin-loaders__title">Presets del Loader</h1>
          <p className="admin-loaders__subtitle">
            Administrá las configuraciones visuales del logo animado de VINDA.
          </p>
        </div>
        <button
          type="button"
          className="admin-loaders__btn-primary"
          onClick={() => setModalPreset({})}
        >
          <Plus size={16} />
          Nuevo Preset
        </button>
      </div>

      {/* Tabla */}
      <div className="admin-loaders__table-wrap">
        {loading ? (
          <div className="admin-loaders__empty">Cargando presets...</div>
        ) : presets.length === 0 ? (
          <div className="admin-loaders__empty">No hay presets configurados. Creá el primero.</div>
        ) : (
          <table className="admin-loaders__table">
            <thead>
              <tr>
                <th>Vista previa</th>
                <th>Nombre</th>
                <th>Creado</th>
                <th>Actualizado</th>
                <th>Acciones</th>
              </tr>
            </thead>
            <tbody>
              {presets.map((preset) => {
                const isCanonical = CANONICAL_NAMES.has(preset.name);
                const presetConfig = preset.config || {};
                return (
                  <tr key={preset.id}>
                    <td>
                      <div className="admin-loaders__preview-cell">
                        <VindaOrbitLoaderV3
                          {...presetConfig}
                          color={previewColor}
                          size={56}
                        />
                      </div>
                    </td>
                    <td>
                      <div className="admin-loaders__name-cell">
                        <span>{preset.name}</span>
                        {isCanonical && (
                          <span className="admin-loaders__badge">
                            <ShieldCheck size={10} />
                            Protegido
                          </span>
                        )}
                      </div>
                    </td>
                    <td>{formatDate(preset.createdAt)}</td>
                    <td>{formatDate(preset.updatedAt)}</td>
                    <td>
                      <div className="admin-loaders__actions">
                        <button
                          type="button"
                          className="admin-loaders__btn-icon"
                          title="Editar"
                          onClick={() => setModalPreset(preset)}
                        >
                          <Pencil size={15} />
                        </button>
                        <button
                          type="button"
                          className={`admin-loaders__btn-icon${!isCanonical ? ' admin-loaders__btn-icon--danger' : ''}`}
                          title={isCanonical ? 'Preset protegido — no se puede eliminar' : 'Eliminar'}
                          disabled={isCanonical || deletingId === preset.id}
                          onClick={() => !isCanonical && setDeleteTarget(preset)}
                        >
                          <Trash2 size={15} />
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </div>

      {/* Modal crear / editar */}
      {modalPreset !== null && (
        <PresetModal
          preset={Object.keys(modalPreset).length === 0 ? null : modalPreset}
          onClose={() => setModalPreset(null)}
          onSave={handleSaved}
        />
      )}

      {/* Modal confirmar eliminación */}
      {deleteTarget && (
        <DeleteConfirmModal
          presetName={deleteTarget.name}
          onConfirm={handleDeleteConfirmed}
          onCancel={() => setDeleteTarget(null)}
        />
      )}
    </div>
  );
}
