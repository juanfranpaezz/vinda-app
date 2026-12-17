import React, { useEffect, useState, useCallback } from 'react';
import { reminderConfigAPI } from '../../services/api/reminderConfigAPI';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './ReminderConfigSettings.css';

const MAX_CONFIGS = 10;

/** Convierte horas a texto legible: 1 → "1 hora", 24 → "24 horas (1 día)", etc. */
function hoursLabel(h) {
  if (h === 1) return '1 hora antes';
  if (h < 24)  return `${h} horas antes`;
  const days = Math.floor(h / 24);
  const rem  = h % 24;
  if (rem === 0) return `${days} día${days > 1 ? 's' : ''} antes (${h}h)`;
  return `${days}d ${rem}h antes (${h}h)`;
}

/**
 * Panel de configuración de recordatorios automáticos para el owner.
 * Props:
 *   companyId : number
 */
const ReminderConfigSettings = ({ companyId }) => {
  const [configs, setConfigs]     = useState([]);
  const [loading, setLoading]     = useState(true);
  const [saving,  setSaving]      = useState(false);

  // form nuevo config
  const [newHours,         setNewHours]         = useState('');
  const [newNotifyClient,  setNewNotifyClient]  = useState(true);
  const [newNotifyPro,     setNewNotifyPro]     = useState(false);
  const [formError,        setFormError]        = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await reminderConfigAPI.list(companyId);
      setConfigs(data || []);
    } catch {
      showToast('Error al cargar recordatorios', 'error');
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => { load(); }, [load]);

  const validateNew = () => {
    const h = parseInt(newHours, 10);
    if (!newHours || isNaN(h)) return 'Ingresá un número válido de horas.';
    if (h < 1)     return 'El mínimo es 1 hora antes.';
    if (h > 8760)  return 'El máximo es 8760 horas (1 año).';
    if (configs.length >= MAX_CONFIGS)
      return `Máximo ${MAX_CONFIGS} recordatorios por empresa.`;
    if (configs.some((c) => c.hoursBefore === h))
      return `Ya existe un recordatorio para ${hoursLabel(h)}.`;
    if (!newNotifyClient && !newNotifyPro)
      return 'Activá al menos una de las opciones (cliente o profesional).';
    return '';
  };

  const handleCreate = async () => {
    const err = validateNew();
    if (err) { setFormError(err); return; }
    setFormError('');
    setSaving(true);
    try {
      await reminderConfigAPI.create(companyId, {
        hoursBefore:       parseInt(newHours, 10),
        isEnabled:         true,
        notifyClient:      newNotifyClient,
        notifyProfessional: newNotifyPro,
      });
      setNewHours('');
      setNewNotifyClient(true);
      setNewNotifyPro(false);
      await load();
      showToast('Recordatorio creado', 'success');
    } catch (e) {
      showToast(e.message || 'Error al crear recordatorio', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleToggleEnabled = async (config) => {
    try {
      await reminderConfigAPI.update(companyId, config.id, {
        isEnabled: !config.isEnabled,
      });
      setConfigs((prev) =>
        prev.map((c) => c.id === config.id ? { ...c, isEnabled: !c.isEnabled } : c));
    } catch {
      showToast('Error al actualizar', 'error');
    }
  };

  const handleToggleTarget = async (config, field) => {
    const update = { [field]: !config[field] };
    // Al menos uno debe quedar activo
    const willBeClient = field === 'notifyClient' ? !config.notifyClient : config.notifyClient;
    const willBePro    = field === 'notifyProfessional' ? !config.notifyProfessional : config.notifyProfessional;
    if (!willBeClient && !willBePro) {
      showToast('Al menos uno de los destinatarios debe estar activo', 'error');
      return;
    }
    try {
      await reminderConfigAPI.update(companyId, config.id, update);
      setConfigs((prev) =>
        prev.map((c) => c.id === config.id ? { ...c, ...update } : c));
    } catch {
      showToast('Error al actualizar', 'error');
    }
  };

  const handleDelete = async (config) => {
    if (!await showConfirm(`¿Eliminar el recordatorio de ${hoursLabel(config.hoursBefore)}?`, { title: 'Eliminar recordatorio', confirmText: 'Eliminar', danger: true })) return;
    try {
      await reminderConfigAPI.remove(companyId, config.id);
      setConfigs((prev) => prev.filter((c) => c.id !== config.id));
      showToast('Recordatorio eliminado', 'success');
    } catch {
      showToast('Error al eliminar', 'error');
    }
  };

  if (loading) return (
    <div className="reminder-config__loading">
      <LoadingSpinnerBlock size="sm" minHeight="120px" />
    </div>
  );

  return (
    <div>
      {/* Header */}
      <div className="reminder-config__header">
        <h3 className="reminder-config__title">
           Recordatorios automáticos
        </h3>
        <p className="reminder-config__description">
          El sistema envía notificaciones automáticas antes de cada turno confirmado.
          Los avisos al profesional solo se envían si tiene cuenta en VINDA.
        </p>
      </div>

      {/* Lista de configs existentes */}
      {configs.length === 0 ? (
        <div className="reminder-config__empty">
          Sin recordatorios configurados
        </div>
      ) : (
        <div className="reminder-config__list">
          {configs.map((cfg) => (
            <div key={cfg.id} className={`reminder-config__item ${cfg.isEnabled ? 'reminder-config__item--enabled' : 'reminder-config__item--disabled'}`}>
              {/* Tiempo */}
              <div className="reminder-config__time">
                <div className="reminder-config__time-label">
                   {hoursLabel(cfg.hoursBefore)}
                </div>
                <div className="reminder-config__targets">
                  <TargetChip
                    active={cfg.notifyClient}
                    label="Cliente"
                    onClick={() => handleToggleTarget(cfg, 'notifyClient')}
                  />
                  <TargetChip
                    active={cfg.notifyProfessional}
                    label="Profesional"
                    onClick={() => handleToggleTarget(cfg, 'notifyProfessional')}
                  />
                </div>
              </div>

              {/* Acciones */}
              <div className="reminder-config__actions">
                {/* Toggle on/off */}
                <button
                  onClick={() => handleToggleEnabled(cfg)}
                  title={cfg.isEnabled ? 'Desactivar' : 'Activar'}
                  className={`reminder-config__toggle-btn ${cfg.isEnabled ? 'reminder-config__toggle-btn--active' : 'reminder-config__toggle-btn--inactive'}`}
                >
                  {cfg.isEnabled ? ' Activo' : 'Inactivo'}
                </button>
                {/* Eliminar */}
                <button
                  onClick={() => handleDelete(cfg)}
                  title="Eliminar"
                  className="reminder-config__delete-btn"
                >

                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Formulario nuevo config */}
      {configs.length < MAX_CONFIGS ? (
        <div className="reminder-config__form">
          <div className="reminder-config__form-title">
            + Agregar recordatorio
          </div>

          <div className="reminder-config__form-row">
            {/* Input horas */}
            <div className="reminder-config__form-field">
              <label className="reminder-config__form-label">Horas antes del turno</label>
              <div className="reminder-config__form-input-row">
                <input
                  type="number"
                  min="1"
                  max="8760"
                  value={newHours}
                  onChange={(e) => { setNewHours(e.target.value); setFormError(''); }}
                  placeholder="ej: 48"
                  className={`reminder-config__hours-input ${formError ? 'reminder-config__hours-input--error' : ''}`}
                />
                {newHours && !isNaN(parseInt(newHours, 10)) && parseInt(newHours, 10) >= 1 && (
                  <span className="reminder-config__hours-preview">
                    = {hoursLabel(parseInt(newHours, 10))}
                  </span>
                )}
              </div>
            </div>

            {/* Destinatarios */}
            <div className="reminder-config__form-field">
              <label className="reminder-config__form-label">Notificar a</label>
              <div className="reminder-config__form-targets">
                <CheckChip
                  checked={newNotifyClient}
                  onChange={setNewNotifyClient}
                  label="Cliente"
                />
                <CheckChip
                  checked={newNotifyPro}
                  onChange={setNewNotifyPro}
                  label="Profesional"
                />
              </div>
            </div>

            {/* Botón agregar */}
            <button
              onClick={handleCreate}
              disabled={saving}
              className="reminder-config__add-btn"
            >
              {saving ? '...' : '+ Agregar'}
            </button>
          </div>

          {formError && (
            <div className="reminder-config__form-error">
               {formError}
            </div>
          )}
        </div>
      ) : (
        <div className="reminder-config__limit-warning">
           Límite de {MAX_CONFIGS} recordatorios alcanzado. Eliminá uno antes de agregar otro.
        </div>
      )}
    </div>
  );
};

/** Chip toggle inline para destinatario (cliente/profesional). */
const TargetChip = ({ active, label, onClick }) => (
  <button
    onClick={onClick}
    className={`reminder-config__target-chip ${active ? 'reminder-config__target-chip--active' : 'reminder-config__target-chip--inactive'}`}
  >
    {active ? ' ' : ''}{label}
  </button>
);

/** Checkbox-style chip para el formulario de nuevo config. */
const CheckChip = ({ checked, onChange, label }) => (
  <button
    onClick={() => onChange(!checked)}
    className={`reminder-config__check-chip ${checked ? 'reminder-config__check-chip--checked' : 'reminder-config__check-chip--unchecked'}`}
  >
    {checked ? ' ' : ''}{label}
  </button>
);

export default ReminderConfigSettings;
