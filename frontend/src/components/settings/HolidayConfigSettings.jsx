import React, { useEffect, useState, useCallback, useRef } from 'react';
import { holidayConfigAPI } from '../../services/api/holidayConfigAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './HolidayConfigSettings.css';

const COUNTRIES = [
  { code: 'AR', label: 'Argentina' },
  { code: 'UY', label: 'Uruguay' },
  { code: 'CL', label: 'Chile' },
  { code: 'BR', label: 'Brasil' },
  { code: 'MX', label: 'México' },
  { code: 'CO', label: 'Colombia' },
  { code: 'ES', label: 'España' },
  { code: 'US', label: 'Estados Unidos' },
];

const today = new Date().toISOString().split('T')[0];

function formatDate(dateStr) {
  const d = new Date(dateStr + 'T00:00:00');
  return d.toLocaleDateString('es-AR', { weekday: 'short', day: 'numeric', month: 'long' });
}

/**
 * Panel de configuración de feriados para el owner.
 *
 * Props:
 *   companyId : number
 */
const HolidayConfigSettings = ({ companyId }) => {
  const [data,    setData]    = useState(null);
  const [loading, setLoading] = useState(true);

  // ── estados locales de operaciones en curso ─────────────────────────────────
  const [savingConfig,    setSavingConfig]    = useState(false);
  const [togglingHoliday, setTogglingHoliday] = useState(null); // date string en progreso
  const [bulkWorking,     setBulkWorking]     = useState(false);

  // ── estado del formulario de fecha propia ────────────────────────────────────
  const [customForm, setCustomForm] = useState({ date: today, reason: '', repeatYearly: false });
  const [addingCustom, setAddingCustom] = useState(false);
  const [removingCustomId, setRemovingCustomId] = useState(null);

  // Ref para debounce de cambio de país
  const countryDebounce = useRef(null);

  // ── carga ────────────────────────────────────────────────────────────────────

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await holidayConfigAPI.getConfig(companyId);
      setData(res);
    } catch {
      showToast('Error cargando configuración de feriados', 'error');
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => { load(); }, [load]);

  // ── auto-save config principal ───────────────────────────────────────────────

  const saveCountryCode = useCallback(async (countryCode) => {
    setSavingConfig(true);
    try {
      await holidayConfigAPI.updateConfig(companyId, { considerHolidays: true, countryCode });
      await load();
    } catch {
      showToast('Error guardando configuración', 'error');
    } finally {
      setSavingConfig(false);
    }
  }, [companyId, load]);

  const handleCountryChange = (e) => {
    const code = e.target.value;
    setData(prev => ({ ...prev, countryCode: code }));
    clearTimeout(countryDebounce.current);
    countryDebounce.current = setTimeout(() => {
      saveCountryCode(code);
    }, 600);
  };

  // ── toggle individual de feriado ─────────────────────────────────────────────

  const toggleExclusion = async (holiday) => {
    if (togglingHoliday) return; // evitar clicks múltiples
    const isExcluded = (data.excludedDates ?? new Set()).has
      ? (data.excludedDates).has(holiday.date)
      : Array.isArray(data.excludedDates) && data.excludedDates.includes(holiday.date);

    setTogglingHoliday(holiday.date);
    try {
      if (isExcluded) {
        // Desmarcar: volver a bloquear
        await holidayConfigAPI.removeExclusion(companyId, holiday.date);
        setData(prev => {
          const next = new Set(prev.excludedDates ?? []);
          next.delete(holiday.date);
          return { ...prev, excludedDates: [...next] };
        });
      } else {
        // Marcar: trabajar ese día
        await holidayConfigAPI.addExclusion(companyId, { date: holiday.date, name: holiday.name });
        setData(prev => {
          const next = new Set(prev.excludedDates ?? []);
          next.add(holiday.date);
          return { ...prev, excludedDates: [...next] };
        });
      }
    } catch (err) {
      showToast('Error actualizando feriado', 'error');
      // Recargar para sincronizar estado real
      load();
    } finally {
      setTogglingHoliday(null);
    }
  };

  // ── marcar / desmarcar todos ─────────────────────────────────────────────────

  // "Marcar todos" = marcar todos como feriados = quitar todas las exclusiones
  const handleMarkAll = async () => {
    if (bulkWorking) return;
    setBulkWorking(true);
    try {
      await holidayConfigAPI.removeAllExclusions(companyId);
      setData(prev => ({ ...prev, excludedDates: [] }));
      showToast('Todos los feriados marcados — no se generarán turnos', 'success');
    } catch {
      showToast('Error marcando feriados', 'error');
      load();
    } finally {
      setBulkWorking(false);
    }
  };

  // "Desmarcar todos" = trabajar en todos = agregar todas a exclusiones
  const handleUnmarkAll = async () => {
    if (bulkWorking || !data?.holidays?.length) return;
    setBulkWorking(true);
    try {
      const items = (data.holidays ?? []).map(h => ({ date: h.date, name: h.name }));
      await holidayConfigAPI.addExclusionsBulk(companyId, items);
      setData(prev => ({
        ...prev,
        excludedDates: (prev.holidays ?? []).map(h => h.date),
      }));
      showToast('Todos los feriados desmarcados — se trabaja en todos', 'success');
    } catch {
      showToast('Error desmarcando feriados', 'error');
      load();
    } finally {
      setBulkWorking(false);
    }
  };

  // ── fechas propias ────────────────────────────────────────────────────────────

  const handleAddCustom = async (e) => {
    e.preventDefault();
    if (!customForm.date) return;
    setAddingCustom(true);
    try {
      const res =       await holidayConfigAPI.addCustomBlockedDate(companyId, {
        date: customForm.date,
        reason: customForm.reason || null,
        repeatYearly: customForm.repeatYearly,
      });
      setData(prev => ({
        ...prev,
        customBlockedDates: [...(prev.customBlockedDates ?? []), res],
      }));
      setCustomForm({ date: today, reason: '', repeatYearly: false });
      showToast('Fecha bloqueada agregada', 'success');
    } catch (err) {
      const msg = err?.message || 'Error agregando fecha';
      showToast(msg, 'error');
    } finally {
      setAddingCustom(false);
    }
  };

  const handleRemoveCustom = async (id) => {
    setRemovingCustomId(id);
    try {
      await holidayConfigAPI.removeCustomBlockedDate(companyId, id);
      setData(prev => ({
        ...prev,
        customBlockedDates: (prev.customBlockedDates ?? []).filter(d => d.id !== id),
      }));
    } catch {
      showToast('Error eliminando fecha', 'error');
    } finally {
      setRemovingCustomId(null);
    }
  };

  // ── render ────────────────────────────────────────────────────────────────────

  if (loading) {
    return (
      <div className="hcs-loading-wrap">
        <LoadingSpinnerBlock minHeight="180px" />
      </div>
    );
  }

  const excludedSet    = new Set(data?.excludedDates ?? []);
  const holidays       = data?.holidays ?? [];
  const customBlocked  = data?.customBlockedDates ?? [];
  // "Marcado" ahora significa "es feriado" (NO excluido)
  const allMarked  = holidays.length > 0 && holidays.every(h => !excludedSet.has(h.date));
  const noneMarked = holidays.length > 0 && holidays.every(h => excludedSet.has(h.date));

  return (
    <div className="hcs-root">

      {/* ── Nota informativa ── */}
      <div className="hcs-info-banner">
        <span className="hcs-info-icon"></span>
        <span>
          Marcá los días que son feriados para tu empresa — no se generarán turnos en esas fechas.
          Desmarcá los que sí trabajás normalmente.
        </span>
      </div>

      {/* ── Selector de país (auto-save) ── */}
      <div>
        <label className="hcs-country-label">
          País
        </label>
        <select
          value={data.countryCode ?? 'AR'}
          onChange={handleCountryChange}
          disabled={savingConfig}
          className="hcs-country-select"
        >
          {COUNTRIES.map(c => (
            <option key={c.code} value={c.code}>{c.label}</option>
          ))}
        </select>
        {savingConfig && (
          <span className="hcs-saving-hint">
            Guardando…
          </span>
        )}
      </div>

      {/* ── Lista de feriados del año ── */}
      {holidays.length > 0 && (
        <div>
          {/* Header con acciones bulk */}
          <div className="hcs-holidays-header">
            <div className="hcs-holidays-title">
              Feriados {new Date().getFullYear()}
            </div>
            <div className="hcs-bulk-actions">
              <button
                data-testid="btn-mark-all-holidays"
                onClick={handleMarkAll}
                disabled={bulkWorking || allMarked}
                className={`hcs-bulk-btn ${(bulkWorking || allMarked) ? 'hcs-bulk-btn--disabled' : 'hcs-bulk-btn--enabled'}`}
              >
                {bulkWorking ? 'Procesando…' : 'Marcar todos'}
              </button>
              <button
                data-testid="btn-unmark-all-holidays"
                onClick={handleUnmarkAll}
                disabled={bulkWorking || noneMarked}
                className={`hcs-bulk-btn ${(bulkWorking || noneMarked) ? 'hcs-bulk-btn--disabled' : 'hcs-bulk-btn--enabled'}`}
              >
                Desmarcar todos
              </button>
            </div>
          </div>

          <div className="hcs-holiday-list">
            {holidays.map(h => {
              const isExcluded = excludedSet.has(h.date);
              const isLoading  = togglingHoliday === h.date;
              return (
                <label
                  key={h.date}
                  data-testid={`holiday-row-${h.date}`}
                  className={`hcs-holiday-row ${isLoading ? 'hcs-holiday-row--loading' : ''} ${(isLoading || bulkWorking) ? 'hcs-holiday-row--busy' : ''}`}
                >
                  <input
                    type="checkbox"
                    checked={!isExcluded}
                    disabled={isLoading || bulkWorking}
                    onChange={() => toggleExclusion(h)}
                    className="hcs-holiday-checkbox"
                  />
                  <div className="hcs-holiday-info">
                    <span className="hcs-holiday-name">
                      {h.name}
                    </span>
                    <span className="hcs-holiday-date">
                      {formatDate(h.date)}
                    </span>
                  </div>
                  {isLoading && (
                    <span className="hcs-holiday-saving">Guardando…</span>
                  )}
                  {isExcluded && !isLoading && (
                    <span className="hcs-holiday-work-badge">
                      Trabajan
                    </span>
                  )}
                </label>
              );
            })}
          </div>

        </div>
      )}

      {holidays.length === 0 && (
        <div className="hcs-no-holidays">
           No se encontraron feriados para el país seleccionado.
        </div>
      )}

      {/* ── Días no laborables propios ── */}
      <div className="hcs-custom-section">
        <div className="hcs-custom-title">
          Días no laborables propios
        </div>
        <div className="hcs-custom-desc">
          Fechas específicas en las que tu empresa no trabaja (cumpleaños, cierres especiales, etc.).
          No se generarán turnos en esos días.
        </div>

        {/* Formulario agregar fecha propia */}
        <form onSubmit={handleAddCustom} className="hcs-custom-form">
          <div className="hcs-form-group">
            <label className="hcs-form-label">
              Fecha
            </label>
            <input
              type="date"
              value={customForm.date}
              min={today}
              onChange={e => setCustomForm(p => ({ ...p, date: e.target.value }))}
              required
              className="hcs-form-input"
            />
          </div>
          <div className="hcs-form-group hcs-form-group--flex">
            <label className="hcs-form-label">
              Motivo (opcional)
            </label>
            <input
              type="text"
              value={customForm.reason}
              onChange={e => setCustomForm(p => ({ ...p, reason: e.target.value }))}
              placeholder="Ej: Cumpleaños, cierre por mudanza…"
              maxLength={255}
              className="hcs-form-input"
            />
          </div>
          {/* Toggle repetición anual */}
          <div className="hcs-form-group hcs-form-group--end">
            <label className="hcs-form-label">
              Repetición
            </label>
            <label className={`hcs-repeat-label ${customForm.repeatYearly ? 'hcs-repeat-label--active' : 'hcs-repeat-label--inactive'}`}>
              <input
                type="checkbox"
                checked={customForm.repeatYearly}
                onChange={e => setCustomForm(p => ({ ...p, repeatYearly: e.target.checked }))}
                className="hcs-repeat-checkbox"
              />
              <span className={customForm.repeatYearly ? 'hcs-repeat-text--active' : 'hcs-repeat-text--inactive'}>
                Se repite todos los años
              </span>
            </label>
          </div>

          <button
            type="submit"
            disabled={addingCustom}
            data-testid="btn-add-custom-blocked"
            className={`hcs-add-btn ${addingCustom ? 'hcs-add-btn--disabled' : 'hcs-add-btn--enabled'}`}
          >
            {addingCustom ? 'Agregando…' : '+ Agregar'}
          </button>
        </form>

        {/* Lista de fechas propias */}
        {customBlocked.length === 0 ? (
          <div className="hcs-custom-empty">
            Sin fechas personalizadas. Podés agregar vacaciones, cierres especiales, etc.
          </div>
        ) : (
          <div className="hcs-custom-list">
            {customBlocked.map(d => (
              <div
                key={d.id}
                data-testid={`custom-blocked-row-${d.id}`}
                className="hcs-custom-row"
              >
                <div className="hcs-custom-info">
                  <span className="hcs-custom-date">
                    {formatDate(d.date)}
                  </span>
                  {d.reason && (
                    <span className="hcs-custom-reason">
                      — {d.reason}
                    </span>
                  )}
                  {d.repeatYearly && (
                    <span className="hcs-yearly-badge">
                       Anual
                    </span>
                  )}
                </div>
                <button
                  onClick={() => handleRemoveCustom(d.id)}
                  disabled={removingCustomId === d.id}
                  className="hcs-remove-btn"
                >
                  {removingCustomId === d.id ? '…' : 'Eliminar'}
                </button>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
};

export default HolidayConfigSettings;
