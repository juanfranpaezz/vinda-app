import React, { useState, useMemo } from 'react';
import Modal from './ui/Modal';
import Button from './ui/Button';
import Input from './ui/Input';
import Select from './ui/Select';
import { formatLocalDate } from '../utils/weekdayUtils';

// Mapping castellano → DayOfWeek (backend espera nombres en inglés).
// Orden ISO: 1=Lunes … 7=Domingo. Para WEEKLY/BIWEEKLY el usuario marca
// los días de la semana adicionales que también quedan bloqueados.
const WEEKDAYS = [
  { value: 'MONDAY', label: 'Lunes' },
  { value: 'TUESDAY', label: 'Martes' },
  { value: 'WEDNESDAY', label: 'Miércoles' },
  { value: 'THURSDAY', label: 'Jueves' },
  { value: 'FRIDAY', label: 'Viernes' },
  { value: 'SATURDAY', label: 'Sábado' },
  { value: 'SUNDAY', label: 'Domingo' },
];

// Tope máximo de recurrencia: 1 año desde hoy. El backend impone el mismo límite
// para acotar el costo del cálculo de disponibilidad (DEFAULT_HORIZON_DAYS=365).
const MAX_RECURRENCE_HORIZON_DAYS = 365;

const ScheduleExceptionModal = ({ isOpen, onClose, onSave, date, type = 'EXTRA_OPEN' }) => {
  const [formData, setFormData] = useState({
    date: date || formatLocalDate(new Date()),
    type: type,
    startTime: '',
    endTime: '',
    reason: '',
    recurrenceType: 'NONE',
    recurrenceEndDate: '',
    daysOfWeek: [], // Set de strings (WEEKDAYS.value); CSV se arma en submit
  });
  const [errors, setErrors] = useState({});

  // Máximo recurrenceEndDate seleccionable: hoy + 1 año.
  const maxRecurrenceEndDate = useMemo(() => {
    const d = new Date();
    d.setDate(d.getDate() + MAX_RECURRENCE_HORIZON_DAYS);
    return formatLocalDate(d);
  }, []);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({ ...prev, [name]: value }));
    if (errors[name]) {
      setErrors((prev) => ({ ...prev, [name]: null }));
    }
  };

  const toggleWeekday = (dayValue) => {
    setFormData((prev) => {
      const next = prev.daysOfWeek.includes(dayValue)
        ? prev.daysOfWeek.filter((d) => d !== dayValue)
        : [...prev.daysOfWeek, dayValue];
      return { ...prev, daysOfWeek: next };
    });
  };

  // Preview: cuántas fechas concretas va a bloquear esta excepción.
  // Lógica espejo del backend (ScheduleExceptionRecurrenceHelper). Mantener en sync.
  const previewOccurrences = useMemo(() => {
    if (!formData.date) return [];
    const anchor = new Date(formData.date + 'T00:00:00');
    const dayMap = { SUNDAY: 0, MONDAY: 1, TUESDAY: 2, WEDNESDAY: 3, THURSDAY: 4, FRIDAY: 5, SATURDAY: 6 };
    const reverseDayMap = ['SUNDAY','MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY'];

    if (formData.recurrenceType === 'NONE') return [anchor];

    const end = formData.recurrenceEndDate
      ? new Date(formData.recurrenceEndDate + 'T00:00:00')
      : (() => {
          const e = new Date(anchor);
          e.setDate(e.getDate() + MAX_RECURRENCE_HORIZON_DAYS);
          return e;
        })();

    // Set de días-de-semana activos
    const activeDays = formData.daysOfWeek.length > 0
      ? formData.daysOfWeek.map((d) => dayMap[d])
      : [anchor.getDay()];

    const result = [];
    const cursor = new Date(anchor);
    // Anchor Monday-week reference for biweekly parity
    const anchorMonday = new Date(anchor);
    anchorMonday.setDate(anchor.getDate() - ((anchor.getDay() + 6) % 7));

    // Hard cap to avoid runaway preview rendering (~365 días * 7 días/sem)
    let safety = 0;
    while (cursor <= end && safety < 500) {
      safety++;
      const cursorDay = cursor.getDay();
      const matchesDay = activeDays.includes(cursorDay);

      if (formData.recurrenceType === 'WEEKLY' && matchesDay) {
        result.push(new Date(cursor));
      } else if (formData.recurrenceType === 'BIWEEKLY' && matchesDay) {
        // Parity check on Monday-aligned weeks
        const cursorMonday = new Date(cursor);
        cursorMonday.setDate(cursor.getDate() - ((cursor.getDay() + 6) % 7));
        const weeksDiff = Math.round((cursorMonday - anchorMonday) / (7 * 24 * 60 * 60 * 1000));
        if (weeksDiff % 2 === 0) result.push(new Date(cursor));
      } else if (formData.recurrenceType === 'MONTHLY' && cursor.getDate() === anchor.getDate()) {
        result.push(new Date(cursor));
      }
      cursor.setDate(cursor.getDate() + 1);
    }
    return result;
  }, [formData.date, formData.recurrenceType, formData.recurrenceEndDate, formData.daysOfWeek]);

  const validate = () => {
    const newErrors = {};
    if (!formData.startTime) newErrors.startTime = 'La hora de inicio es obligatoria';
    if (!formData.endTime) newErrors.endTime = 'La hora de fin es obligatoria';
    if (formData.startTime && formData.endTime && formData.startTime >= formData.endTime) {
      newErrors.endTime = 'La hora de fin debe ser posterior a la hora de inicio';
    }
    if (formData.recurrenceType !== 'NONE'
        && formData.recurrenceEndDate
        && formData.recurrenceEndDate < formData.date) {
      newErrors.recurrenceEndDate = 'La fecha final debe ser posterior a la fecha de inicio';
    }
    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    if (!validate()) return;

    const payload = {
      date: formData.date,
      type: formData.type,
      startTime: formData.startTime,
      endTime: formData.endTime,
      reason: formData.reason || null,
    };

    // Solo enviar campos de recurrencia si el usuario eligió recurrencia.
    // Si recurrenceType=NONE no mandamos los campos (back-compat con clientes viejos).
    if (formData.recurrenceType !== 'NONE') {
      payload.recurrenceType = formData.recurrenceType;
      if (formData.recurrenceEndDate) {
        payload.recurrenceEndDate = formData.recurrenceEndDate;
      }
      if (formData.daysOfWeek.length > 0
          && (formData.recurrenceType === 'WEEKLY' || formData.recurrenceType === 'BIWEEKLY')) {
        payload.daysOfWeek = formData.daysOfWeek.join(',');
      }
    }

    onSave(payload);
  };

  const handleClose = () => {
    setFormData({
      date: date || formatLocalDate(new Date()),
      type: type,
      startTime: '',
      endTime: '',
      reason: '',
      recurrenceType: 'NONE',
      recurrenceEndDate: '',
      daysOfWeek: [],
    });
    setErrors({});
    onClose();
  };

  const modalTitle = type === 'EXTRA_OPEN' ? 'Agregar Horario Extra' : 'Bloquear Horario';
  const isRecurrent = formData.recurrenceType !== 'NONE';
  const showWeekdaySelector = formData.recurrenceType === 'WEEKLY' || formData.recurrenceType === 'BIWEEKLY';

  return (
    <Modal isOpen={isOpen} onClose={handleClose} title={modalTitle}>
      <form onSubmit={handleSubmit}>
        <Input
          label="Fecha"
          type="date"
          name="date"
          value={formData.date}
          onChange={handleChange}
          disabled
        />

        <Select
          label="Tipo"
          name="type"
          value={formData.type}
          onChange={handleChange}
          options={[
            { value: 'EXTRA_OPEN', label: 'Horario Extra' },
            { value: 'BLOCKED', label: 'Horario Bloqueado' },
          ]}
        />

        <Input
          label="Hora de inicio"
          type="time"
          name="startTime"
          value={formData.startTime}
          onChange={handleChange}
          error={errors.startTime}
          required
        />

        <Input
          label="Hora de fin"
          type="time"
          name="endTime"
          value={formData.endTime}
          onChange={handleChange}
          error={errors.endTime}
          required
        />

        <Input
          label="Motivo (opcional)"
          type="text"
          name="reason"
          value={formData.reason}
          onChange={handleChange}
          placeholder="Ej: Cita personal, Feriado"
        />

        <Select
          label="Repetición"
          name="recurrenceType"
          value={formData.recurrenceType}
          onChange={handleChange}
          options={[
            { value: 'NONE', label: 'Una sola fecha' },
            { value: 'WEEKLY', label: 'Cada semana' },
            { value: 'BIWEEKLY', label: 'Cada 2 semanas' },
            { value: 'MONTHLY', label: 'Cada mes (mismo día)' },
          ]}
        />

        {isRecurrent && (
          <>
            <Input
              label="Repetir hasta"
              type="date"
              name="recurrenceEndDate"
              value={formData.recurrenceEndDate}
              onChange={handleChange}
              min={formData.date}
              max={maxRecurrenceEndDate}
              error={errors.recurrenceEndDate}
            />
            <p style={{ marginTop: '-1rem', marginBottom: '1rem', fontSize: '0.75rem', color: 'var(--color-text-secondary, #666)' }}>
              Máximo {MAX_RECURRENCE_HORIZON_DAYS} días desde hoy. Si lo dejás vacío usamos ese tope automáticamente.
            </p>

            {showWeekdaySelector && (
              <div style={{ margin: '0.75rem 0' }}>
                <label style={{ fontSize: '0.875rem', fontWeight: 600, display: 'block', marginBottom: '0.5rem' }}>
                  Días de la semana (opcional — si no seleccionás ninguno, usamos el día de la fecha)
                </label>
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.5rem' }}>
                  {WEEKDAYS.map((d) => {
                    const active = formData.daysOfWeek.includes(d.value);
                    return (
                      <button
                        key={d.value}
                        type="button"
                        onClick={() => toggleWeekday(d.value)}
                        style={{
                          padding: '0.5rem 0.75rem',
                          minHeight: '44px',
                          border: active ? '1px solid var(--color-primary, #0f3a5a)' : '1px solid #ccc',
                          backgroundColor: active ? 'var(--color-primary, #0f3a5a)' : '#fff',
                          color: active ? '#fff' : '#333',
                          borderRadius: '4px',
                          cursor: 'pointer',
                          fontSize: '0.875rem',
                        }}
                        aria-pressed={active}
                      >
                        {d.label}
                      </button>
                    );
                  })}
                </div>
              </div>
            )}

            <div style={{
              backgroundColor: '#f5f5f5',
              padding: '0.75rem',
              borderRadius: '4px',
              fontSize: '0.875rem',
              marginTop: '0.75rem',
            }}>
              <strong>Vista previa:</strong>{' '}
              {previewOccurrences.length === 0
                ? 'Sin ocurrencias en el rango seleccionado.'
                : `Esto va a aplicar a ${previewOccurrences.length} fecha${previewOccurrences.length === 1 ? '' : 's'}.`}
              {previewOccurrences.length > 0 && previewOccurrences.length <= 8 && (
                <div style={{ marginTop: '0.5rem', color: '#666' }}>
                  {previewOccurrences.map((d) => d.toLocaleDateString('es-AR', { day: '2-digit', month: 'short' })).join(', ')}
                </div>
              )}
              {previewOccurrences.length > 8 && (
                <div style={{ marginTop: '0.5rem', color: '#666' }}>
                  Primeras: {previewOccurrences.slice(0, 5).map((d) => d.toLocaleDateString('es-AR', { day: '2-digit', month: 'short' })).join(', ')}
                  …
                </div>
              )}
            </div>
          </>
        )}

        <div style={{ display: 'flex', gap: '0.75rem', justifyContent: 'flex-end', marginTop: '2rem' }}>
          <Button type="button" variant="secondary" onClick={handleClose}>
            Cancelar
          </Button>
          <Button type="submit">
            {type === 'EXTRA_OPEN' ? 'Agregar Horario' : 'Bloquear Horario'}
          </Button>
        </div>
      </form>
    </Modal>
  );
};

export default ScheduleExceptionModal;
