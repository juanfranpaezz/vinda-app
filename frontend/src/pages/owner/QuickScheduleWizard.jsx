import React, { useState, useEffect } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { ownerAPI } from '../../services/api/ownerAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './QuickScheduleWizard.css';

/**
 * PV-01: Quick Schedule Wizard
 *
 * Simplified wizard for first-time owners to create available slots in < 5 minutes.
 * Steps:
 *  1. Select working days (Mon-Sun checkboxes)
 *  2. Set start/end time
 *  3. Choose slot duration (15/30/45/60 min)
 *  4. Set capacity per slot (1 or N)
 *  5. Auto-generates slots via existing backend endpoint
 */

const WEEKDAYS = [
  { key: 'MONDAY',    label: 'Lunes',     short: 'Lun' },
  { key: 'TUESDAY',   label: 'Martes',    short: 'Mar' },
  { key: 'WEDNESDAY', label: 'Miércoles', short: 'Mié' },
  { key: 'THURSDAY',  label: 'Jueves',    short: 'Jue' },
  { key: 'FRIDAY',    label: 'Viernes',   short: 'Vie' },
  { key: 'SATURDAY',  label: 'Sábado',    short: 'Sáb' },
  { key: 'SUNDAY',    label: 'Domingo',   short: 'Dom' },
];

const DURATION_OPTIONS = [
  { value: 15, label: '15 min' },
  { value: 30, label: '30 min' },
  { value: 45, label: '45 min' },
  { value: 60, label: '1 hora' },
  { value: 90, label: '1h 30min' },
];

const QuickScheduleWizard = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const config = location.state || {};

  // Wizard state
  const [step, setStep] = useState(1);
  const [selectedDays, setSelectedDays] = useState(['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY']);
  const [startTime, setStartTime] = useState('09:00');
  const [endTime, setEndTime] = useState('18:00');
  const [duration, setDuration] = useState(45);
  const [capacity, setCapacity] = useState(1);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  // Data loaded from backend
  const [branches, setBranches] = useState([]);
  const [rooms, setRooms] = useState([]);
  const [professionals, setProfessionals] = useState([]);
  const [dataLoading, setDataLoading] = useState(true);

  useEffect(() => {
    loadOwnerData();
  }, []);

  const loadOwnerData = async () => {
    try {
      setDataLoading(true);
      const branchesData = await ownerAPI.getBranches();
      setBranches(branchesData || []);

      if (branchesData && branchesData.length > 0) {
        const firstBranch = branchesData[0];
        const roomsData = await ownerAPI.getRooms(firstBranch.id);
        setRooms(roomsData || []);
      }

      try {
        const profsData = await ownerAPI.getProfessionals();
        setProfessionals(profsData || []);
      } catch {
        // Company may have no professionals (owner works alone)
        setProfessionals([]);
      }
    } catch (err) {
      logger.error('Error loading owner data for wizard', err);
      setError('No se pudieron cargar los datos de tu empresa. Asegurate de haber completado el registro.');
    } finally {
      setDataLoading(false);
    }
  };

  const toggleDay = (dayKey) => {
    setSelectedDays(prev =>
      prev.includes(dayKey)
        ? prev.filter(d => d !== dayKey)
        : [...prev, dayKey]
    );
  };

  const getTotalSlots = () => {
    if (!startTime || !endTime || selectedDays.length === 0) return 0;
    const [sh, sm] = startTime.split(':').map(Number);
    const [eh, em] = endTime.split(':').map(Number);
    const totalMinutes = (eh * 60 + em) - (sh * 60 + sm);
    if (totalMinutes <= 0) return 0;
    const slotsPerDay = Math.floor(totalMinutes / duration);
    // Estimate: ~30 business days ahead
    return slotsPerDay * selectedDays.length * 4; // ~4 weeks
  };

  const handleGenerate = async () => {
    if (selectedDays.length === 0) {
      showToast('Seleccioná al menos un día de la semana', 'error');
      return;
    }
    if (!startTime || !endTime) {
      showToast('Definí el horario de inicio y fin', 'error');
      return;
    }
    if (startTime >= endTime) {
      showToast('La hora de fin debe ser posterior a la hora de inicio', 'error');
      return;
    }
    if (rooms.length === 0) {
      showToast('No se encontró ninguna sala. Creá una sucursal primero.', 'error');
      return;
    }

    setLoading(true);
    setError(null);

    try {
      const roomId = rooms[0].id;
      const today = new Date();
      const validFrom = today.toISOString().split('T')[0];
      // Generate 30 days ahead
      const futureDate = new Date(today);
      futureDate.setDate(futureDate.getDate() + 30);
      const validUntil = futureDate.toISOString().split('T')[0];

      const professionalIds = professionals.length > 0
        ? professionals.map(p => p.id)
        : [];

      const dto = {
        daysOfWeek: selectedDays,
        startTime: startTime + ':00',
        endTime: endTime + ':00',
        slotDurationMinutes: duration,
        capacity: capacity,
        validFrom: validFrom,
        validUntil: validUntil,
        forceOverwrite: false,
        professionalIds: professionalIds,
        batchName: 'Quick Setup Wizard',
      };

      const response = await ownerAPI.generateRoomAppointments(roomId, dto);

      const created = response.totalAppointmentsCreated || 0;
      showToast(`Se generaron ${created} turnos disponibles para los próximos 30 días`, 'success');

      // Navigate to setup complete or dashboard
      if (config.companyId) {
        navigate('/owner/setup-complete', { state: config });
      } else {
        navigate('/dashboard/clients');
      }
    } catch (err) {
      logger.error('Error generating appointments', err);
      const msg = err.message || 'Error al generar los turnos. Intentá de nuevo.';
      setError(msg);
      showToast(msg, 'error');
    } finally {
      setLoading(false);
    }
  };

  const canAdvance = () => {
    switch (step) {
      case 1: return selectedDays.length > 0;
      case 2: return startTime && endTime && startTime < endTime;
      case 3: return duration > 0;
      case 4: return capacity >= 1;
      default: return false;
    }
  };

  if (dataLoading) {
    return (
      <div className="qsw-container">
        <div className="qsw-card">
          <div className="qsw-state-box">
            <div className="qsw-spinner" />
            <p className="qsw-state-box__msg">Cargando datos de tu empresa...</p>
          </div>
        </div>
      </div>
    );
  }

  if (error && rooms.length === 0) {
    return (
      <div className="qsw-container">
        <div className="qsw-card">
          <div className="qsw-state-box qsw-state-box--error">
            <p className="qsw-state-box__err">{error}</p>
            <button onClick={() => navigate('/dashboard/branches')} className="qsw-btn-primary">
              Ir a Sucursales
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="qsw-container">
      {/* Progress bar */}
      <div className="qsw-progress">
        {[1, 2, 3, 4].map(s => (
          <div key={s} className={`qsw-progress__dot${s <= step ? ' qsw-progress__dot--active' : ''}`}>
            {s}
          </div>
        ))}
        <div className="qsw-progress__line">
          <div className="qsw-progress__fill" style={{ width: `${((step - 1) / 3) * 100}%` }} />
        </div>
      </div>

      <div className="qsw-card">
        {/* Header */}
        <div className="qsw-header">
          <h1 className="qsw-title">Configuración rápida de turnos</h1>
          <p className="qsw-subtitle">
            En 4 pasos vas a tener tu agenda lista para recibir reservas
          </p>
        </div>

        {/* Step 1: Working days */}
        {step === 1 && (
          <div>
            <h2 className="qsw-step-title">1. ¿Qué días trabajás?</h2>
            <p className="qsw-step-hint">Seleccioná los días en los que vas a recibir turnos</p>
            <div className="qsw-days-grid">
              {WEEKDAYS.map(day => {
                const selected = selectedDays.includes(day.key);
                return (
                  <button
                    key={day.key}
                    type="button"
                    onClick={() => toggleDay(day.key)}
                    className={`qsw-day-chip${selected ? ' qsw-day-chip--selected' : ''}`}
                  >
                    <span className="qsw-day-chip__short">{day.short}</span>
                    <span className="qsw-day-chip__label">{day.label}</span>
                  </button>
                );
              })}
            </div>
            <div className="qsw-quick-actions">
              <button
                type="button"
                className="qsw-link-btn"
                onClick={() => setSelectedDays(['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'])}
              >
                Lunes a Viernes
              </button>
              <button
                type="button"
                className="qsw-link-btn"
                onClick={() => setSelectedDays(WEEKDAYS.map(d => d.key))}
              >
                Todos los días
              </button>
            </div>
          </div>
        )}

        {/* Step 2: Time range */}
        {step === 2 && (
          <div>
            <h2 className="qsw-step-title">2. ¿En qué horario?</h2>
            <p className="qsw-step-hint">Definí el rango horario de atención</p>
            <div className="qsw-time-row">
              <div className="qsw-time-field">
                <label className="qsw-field-label">Desde</label>
                <input
                  type="time"
                  value={startTime}
                  onChange={e => setStartTime(e.target.value)}
                  className="qsw-time-input"
                />
              </div>
              <span className="qsw-time-sep">-</span>
              <div className="qsw-time-field">
                <label className="qsw-field-label">Hasta</label>
                <input
                  type="time"
                  value={endTime}
                  onChange={e => setEndTime(e.target.value)}
                  className="qsw-time-input"
                />
              </div>
            </div>
            {startTime >= endTime && startTime && endTime && (
              <p className="qsw-error">
                La hora de fin debe ser posterior a la de inicio
              </p>
            )}
          </div>
        )}

        {/* Step 3: Duration */}
        {step === 3 && (
          <div>
            <h2 className="qsw-step-title">3. ¿Cuánto dura cada turno?</h2>
            <p className="qsw-step-hint">Elegí la duración estándar de tus turnos</p>
            <div className="qsw-duration-grid">
              {DURATION_OPTIONS.map(opt => {
                const selected = duration === opt.value;
                return (
                  <button
                    key={opt.value}
                    type="button"
                    onClick={() => setDuration(opt.value)}
                    className={`qsw-duration-chip${selected ? ' qsw-duration-chip--selected' : ''}`}
                  >
                    {opt.label}
                  </button>
                );
              })}
            </div>
          </div>
        )}

        {/* Step 4: Capacity */}
        {step === 4 && (
          <div>
            <h2 className="qsw-step-title">4. ¿Cuántas personas por turno?</h2>
            <p className="qsw-step-hint">
              Para atención individual dejá en 1. Para clases grupales, elegí la capacidad.
            </p>
            <div className="qsw-capacity-row">
              <button
                type="button"
                onClick={() => setCapacity(Math.max(1, capacity - 1))}
                className="qsw-capacity-btn"
                disabled={capacity <= 1}
              >
                -
              </button>
              <input
                type="number"
                min={1}
                max={100}
                value={capacity}
                onChange={e => {
                  const v = parseInt(e.target.value);
                  if (!isNaN(v) && v >= 1 && v <= 100) setCapacity(v);
                }}
                className="qsw-capacity-input"
              />
              <button
                type="button"
                onClick={() => setCapacity(Math.min(100, capacity + 1))}
                className="qsw-capacity-btn"
              >
                +
              </button>
            </div>
            <div className="qsw-quick-actions">
              <button type="button" className="qsw-link-btn" onClick={() => setCapacity(1)}>Individual</button>
              <button type="button" className="qsw-link-btn" onClick={() => setCapacity(5)}>5 personas</button>
              <button type="button" className="qsw-link-btn" onClick={() => setCapacity(10)}>10 personas</button>
              <button type="button" className="qsw-link-btn" onClick={() => setCapacity(20)}>20 personas</button>
            </div>

            {/* Summary */}
            <div className="qsw-summary">
              <h3 className="qsw-summary__title">Resumen</h3>
              <div className="qsw-summary-row">
                <span>Días:</span>
                <span className="qsw-summary-row__val">
                  {selectedDays.map(d => WEEKDAYS.find(w => w.key === d)?.short).join(', ')}
                </span>
              </div>
              <div className="qsw-summary-row">
                <span>Horario:</span>
                <span className="qsw-summary-row__val">{startTime} - {endTime}</span>
              </div>
              <div className="qsw-summary-row">
                <span>Duración:</span>
                <span className="qsw-summary-row__val">{DURATION_OPTIONS.find(o => o.value === duration)?.label}</span>
              </div>
              <div className="qsw-summary-row">
                <span>Capacidad:</span>
                <span className="qsw-summary-row__val">{capacity} {capacity === 1 ? 'persona' : 'personas'}</span>
              </div>
              <div className="qsw-summary-row qsw-summary-row--total">
                <span>Turnos estimados:</span>
                <span className="qsw-summary-row__val">~{getTotalSlots()} turnos en 30 días</span>
              </div>
            </div>
          </div>
        )}

        {/* Navigation */}
        <div className="qsw-nav-row">
          {step > 1 ? (
            <button
              type="button"
              onClick={() => setStep(step - 1)}
              className="qsw-btn-secondary"
            >
              Anterior
            </button>
          ) : (
            <button
              type="button"
              onClick={() => {
                if (config.companyId) {
                  navigate('/owner/setup-complete', { state: config });
                } else {
                  navigate('/dashboard/clients');
                }
              }}
              className="qsw-btn-secondary"
            >
              Omitir
            </button>
          )}

          {step < 4 ? (
            <button
              type="button"
              onClick={() => setStep(step + 1)}
              disabled={!canAdvance()}
              className="qsw-btn-primary"
            >
              Siguiente
            </button>
          ) : (
            <button
              type="button"
              onClick={handleGenerate}
              disabled={loading || !canAdvance()}
              className="qsw-btn-primary qsw-btn-primary--success"
            >
              {loading ? 'Generando turnos...' : 'Generar turnos'}
            </button>
          )}
        </div>

        {error && step === 4 && (
          <p className="qsw-error qsw-error--center">
            {error}
          </p>
        )}
      </div>
    </div>
  );
};

// styles moved to QuickScheduleWizard.css

export default QuickScheduleWizard;
