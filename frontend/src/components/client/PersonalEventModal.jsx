import React, { useState, useEffect } from 'react';
import { clientAPI } from '../../services/api/clientAPI';
import { showToast } from '../../utils/showToast';
import GooglePlacesAutocomplete from './GooglePlacesAutocomplete';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './PersonalEventModal.css';

const PRIORITIES = [
  { value: 'FIXED', label: 'Fijo (no suelo moverlo)' },
  { value: 'FLEXIBLE', label: 'Flexible (puedo reprogramar)' },
  { value: 'REMINDER', label: 'Recordatorio (no bloquea agenda)' },
];

const RECURRENCES = [
  { value: 'NONE', label: 'No se repite' },
  { value: 'DAILY', label: 'Cada día' },
  { value: 'WEEKLY', label: 'Cada semana' },
  { value: 'MONTHLY', label: 'Cada mes' },
  { value: 'YEARLY', label: 'Cada año' },
];

const REMINDER_OPTIONS = [
  { value: 15, label: '15 minutos antes' },
  { value: 30, label: '30 minutos antes' },
  { value: 60, label: '1 hora antes' },
  { value: 120, label: '2 horas antes' },
  { value: 1440, label: '1 día antes' },
];

const mapsKey = import.meta.env.VITE_GOOGLE_MAPS_API_KEY;

function toTimeInput(v) {
  if (!v) return '';
  const s = String(v);
  if (s.length >= 5) return s.slice(0, 5);
  return s;
}

/**
 * Crear / editar evento personal del calendario (Fase A).
 */
const PersonalEventModal = ({
  open,
  onClose,
  mode = 'create',
  eventId = null,
  initialDate = null,
  initialStartTime = null,
  initialEndTime = null,
  onSuccess,
}) => {
  const [title, setTitle] = useState('');
  const [date, setDate] = useState('');
  const [startTime, setStartTime] = useState('09:00');
  const [endTime, setEndTime] = useState('10:00');
  const [priority, setPriority] = useState('FIXED');
  const [recurrence, setRecurrence] = useState('NONE');
  const [recurrenceEndDate, setRecurrenceEndDate] = useState('');
  const [location, setLocation] = useState('');
  const [locationPlaceId, setLocationPlaceId] = useState(null);
  const [locationLat, setLocationLat] = useState(null);
  const [locationLng, setLocationLng] = useState(null);
  const [reminderEnabled, setReminderEnabled] = useState(false);
  const [reminderMinutesBefore, setReminderMinutesBefore] = useState(60);
  const [notes, setNotes] = useState('');
  const [loading, setLoading] = useState(false);
  const [deleting, setDeleting] = useState(false);

  useEffect(() => {
    if (!open) return;

    if (mode === 'create') {
      setTitle('');
      setDate(initialDate || new Date().toISOString().split('T')[0]);
      setStartTime(toTimeInput(initialStartTime) || '09:00');
      setEndTime(toTimeInput(initialEndTime) || '10:00');
      setPriority('FIXED');
      setRecurrence('NONE');
      setRecurrenceEndDate('');
      setLocation('');
      setLocationPlaceId(null);
      setLocationLat(null);
      setLocationLng(null);
      setReminderEnabled(false);
      setReminderMinutesBefore(60);
      setNotes('');
      setLoading(false);
      return;
    }

    if (mode === 'edit' && eventId) {
      let cancelled = false;
      (async () => {
        try {
          setLoading(true);
          const ev = await clientAPI.getPersonalEvent(eventId);
          if (cancelled) return;
          setTitle(ev.title && ev.title !== 'Evento' ? ev.title : '');
          setDate(ev.date || '');
          setStartTime(toTimeInput(ev.startTime));
          setEndTime(toTimeInput(ev.endTime));
          setPriority(ev.priority || 'FIXED');
          setRecurrence(ev.recurrence || 'NONE');
          setRecurrenceEndDate(ev.recurrenceEndDate || '');
          setLocation(ev.location || '');
          setLocationPlaceId(ev.locationPlaceId || null);
          setLocationLat(ev.locationLat ?? null);
          setLocationLng(ev.locationLng ?? null);
          setReminderEnabled(Boolean(ev.reminderEnabled));
          setReminderMinutesBefore(ev.reminderMinutesBefore ?? 60);
          setNotes(ev.notes || '');
        } catch (e) {
          showToast(e.message || 'Error al cargar el evento', 'error');
          onClose();
        } finally {
          if (!cancelled) setLoading(false);
        }
      })();
      return () => {
        cancelled = true;
      };
    }
  }, [open, mode, eventId, initialDate, initialStartTime, initialEndTime, onClose]);

  if (!open) return null;

  const buildPayload = () => {
    const payload = {
      title: title.trim() || null,
      date,
      startTime: startTime.length === 5 ? `${startTime}:00` : startTime,
      endTime: endTime.length === 5 ? `${endTime}:00` : endTime,
      priority,
      recurrence,
      recurrenceEndDate:
        recurrence !== 'NONE' && recurrenceEndDate ? recurrenceEndDate : null,
      location: location.trim() || null,
      locationPlaceId: locationPlaceId || null,
      locationLat: locationLat ?? null,
      locationLng: locationLng ?? null,
      reminderEnabled,
      reminderMinutesBefore: reminderEnabled ? reminderMinutesBefore : null,
      notes: notes.trim() || null,
    };
    return payload;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    try {
      setLoading(true);
      const payload = buildPayload();
      if (mode === 'create') {
        await clientAPI.createPersonalEvent(payload);
        showToast('Evento guardado', 'success');
      } else {
        await clientAPI.updatePersonalEvent(eventId, payload);
        showToast('Evento actualizado', 'success');
      }
      onSuccess?.();
      onClose();
    } catch (err) {
      showToast(err.message || 'Error al guardar', 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleDelete = async () => {
    if (!eventId || !window.confirm('¿Eliminar este evento personal?')) return;
    try {
      setDeleting(true);
      await clientAPI.deletePersonalEvent(eventId);
      showToast('Evento eliminado', 'success');
      onSuccess?.();
      onClose();
    } catch (err) {
      showToast(err.message || 'Error al eliminar', 'error');
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div
      className="pem-overlay"
      role="dialog"
      aria-modal="true"
      aria-labelledby="personal-event-title"
      onClick={(ev) => ev.target === ev.currentTarget && onClose()}
    >
      <div className="pem-modal">
        <div className="pem-header">
          <h2 id="personal-event-title" className="pem-title">
            {mode === 'create' ? 'Nuevo evento personal' : 'Editar evento personal'}
          </h2>
          <button type="button" onClick={onClose} aria-label="Cerrar" className="pem-close-btn">
            ×
          </button>
        </div>

        {loading && mode === 'edit' && !date ? (
          <LoadingSpinnerBlock size="md" minHeight="200px" padding="2rem" />
        ) : (
          <form onSubmit={handleSubmit} className="pem-form">
            <label className="pem-label">
              Título (opcional)
              <input
                type="text"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                placeholder="Evento"
                className="pem-input"
              />
            </label>

            <label className="pem-label">
              Fecha
              <input
                type="date"
                required
                value={date}
                onChange={(e) => setDate(e.target.value)}
                className="pem-input"
              />
            </label>

            <div className="pem-time-grid">
              <label className="pem-label">
                Desde
                <input
                  type="time"
                  required
                  value={startTime}
                  onChange={(e) => setStartTime(e.target.value)}
                  className="pem-input"
                />
              </label>
              <label className="pem-label">
                Hasta
                <input
                  type="time"
                  required
                  value={endTime}
                  onChange={(e) => setEndTime(e.target.value)}
                  className="pem-input"
                />
              </label>
            </div>

            <label className="pem-label">
              Prioridad
              <select
                value={priority}
                onChange={(e) => setPriority(e.target.value)}
                className="pem-select"
              >
                {PRIORITIES.map((p) => (
                  <option key={p.value} value={p.value}>
                    {p.label}
                  </option>
                ))}
              </select>
            </label>

            <label className="pem-label">
              Repetición
              <select
                value={recurrence}
                onChange={(e) => setRecurrence(e.target.value)}
                className="pem-select"
              >
                {RECURRENCES.map((r) => (
                  <option key={r.value} value={r.value}>
                    {r.label}
                  </option>
                ))}
              </select>
            </label>

            {recurrence !== 'NONE' && (
              <label className="pem-label">
                Fin de la repetición (opcional)
                <input
                  type="date"
                  value={recurrenceEndDate}
                  onChange={(e) => setRecurrenceEndDate(e.target.value)}
                  className="pem-input"
                />
                <span className="pem-hint">
                  Si lo dejás vacío, se repite hasta 1 año desde la fecha del evento.
                </span>
              </label>
            )}

            <label className="pem-label">
              Ubicación / dirección
              {mapsKey ? (
                <>
                  <GooglePlacesAutocomplete
                    value={location}
                    onChange={(v) => {
                      setLocation(v);
                      setLocationPlaceId(null);
                      setLocationLat(null);
                      setLocationLng(null);
                    }}
                    onPlaceResolved={({ placeId, lat, lng }) => {
                      setLocationPlaceId(placeId);
                      setLocationLat(lat);
                      setLocationLng(lng);
                    }}
                    disabled={loading || deleting}
                    placeholder="Buscá una dirección o escribí a mano"
                    inputStyle={{ padding: '0.5rem 0.65rem', borderRadius: '8px', border: '1px solid var(--color-border)', fontSize: '0.9375rem' }}
                  />
                  <span className="pem-hint--weighted">
                    Sugerencias de Google Maps (clave en VITE_GOOGLE_MAPS_API_KEY). Podés editar el texto.
                  </span>
                </>
              ) : (
                <input
                  type="text"
                  value={location}
                  onChange={(e) => setLocation(e.target.value)}
                  placeholder="Dirección o lugar"
                  className="pem-input"
                />
              )}
            </label>

            <div className="pem-label pem-reminder-field">
              <label className="pem-reminder-check">
                <input
                  type="checkbox"
                  checked={reminderEnabled}
                  onChange={(e) => setReminderEnabled(e.target.checked)}
                />
                Recordatorio in-app antes del evento
              </label>
              {reminderEnabled && (
                <select
                  value={reminderMinutesBefore}
                  onChange={(e) => setReminderMinutesBefore(Number(e.target.value))}
                  className="pem-select pem-reminder-select"
                >
                  {REMINDER_OPTIONS.map((o) => (
                    <option key={o.value} value={o.value}>
                      {o.label}
                    </option>
                  ))}
                </select>
              )}
            </div>

            <label className="pem-label">
              Notas
              <textarea
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                rows={3}
                className="pem-textarea"
              />
            </label>

            <div className="pem-actions">
              {mode === 'edit' && (
                <button
                  type="button"
                  onClick={handleDelete}
                  disabled={loading || deleting}
                  className="pem-btn pem-btn--delete"
                >
                  {deleting ? 'Eliminando…' : 'Eliminar'}
                </button>
              )}
              <button type="button" onClick={onClose} className="pem-btn pem-btn--cancel">
                Cancelar
              </button>
              <button
                type="submit"
                disabled={loading || deleting}
                className="pem-btn pem-btn--submit"
              >
                {loading ? 'Guardando…' : 'Guardar'}
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
};

export default PersonalEventModal;
