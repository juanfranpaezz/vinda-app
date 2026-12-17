import React, { useState, useEffect, useCallback } from 'react';
import { useAuth } from '../../state/AuthContext';
import { ownerAPI } from '../../services/api/ownerAPI';
import { showToast } from '../../utils/showToast';
import Modal from '../ui/Modal';
import Button from '../ui/Button';
import './QuickScheduleWizard.css';

/**
 * PV-01: Quick Schedule Wizard
 *
 * Simplified wizard for first-time schedule configuration.
 * Steps: 1) Select days  2) Set times  3) Slot duration + capacity  4) Confirm & generate
 *
 * Replaces the complex RoomScheduleModal flow for initial setup.
 * Uses the existing generateRoomAppointments endpoint.
 */

const WEEKDAYS = [
  { value: 'MONDAY',    label: 'Lun', full: 'Lunes' },
  { value: 'TUESDAY',   label: 'Mar', full: 'Martes' },
  { value: 'WEDNESDAY', label: 'Mié', full: 'Miércoles' },
  { value: 'THURSDAY',  label: 'Jue', full: 'Jueves' },
  { value: 'FRIDAY',    label: 'Vie', full: 'Viernes' },
  { value: 'SATURDAY',  label: 'Sáb', full: 'Sábado' },
  { value: 'SUNDAY',    label: 'Dom', full: 'Domingo' },
];

const DURATION_OPTIONS = [
  { value: 15, label: '15 min' },
  { value: 30, label: '30 min' },
  { value: 45, label: '45 min' },
  { value: 60, label: '1 hora' },
  { value: 90, label: '1h 30min' },
  { value: 120, label: '2 horas' },
];

const QuickScheduleWizard = ({ isOpen, onClose, onComplete }) => {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId;

  const [step, setStep] = useState(0); // 0=days, 1=times, 2=duration, 3=confirm
  const [loading, setLoading] = useState(false);
  const [generatingPreview, setGeneratingPreview] = useState(false);

  // Auto-fetched data
  const [roomId, setRoomId] = useState(null);
  const [professionalIds, setProfessionalIds] = useState([]);
  const [serviceId, setServiceId] = useState(null);

  // User inputs
  const [selectedDays, setSelectedDays] = useState(['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY']);
  const [startTime, setStartTime] = useState('09:00');
  const [endTime, setEndTime] = useState('18:00');
  const [slotDuration, setSlotDuration] = useState(60);
  const [capacity, setCapacity] = useState(1);

  // Preview
  const [previewResult, setPreviewResult] = useState(null);

  // Reset on open
  useEffect(() => {
    if (isOpen) {
      setStep(0);
      setPreviewResult(null);
      loadBusinessData();
    }
  }, [isOpen]);

  // Load first branch, room, professional, service automatically
  const loadBusinessData = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    try {
      // Get branches
      const branches = await ownerAPI.getBranches();
      const branchList = branches?.content || branches || [];
      if (!Array.isArray(branchList) || branchList.length === 0) {
        showToast('Primero necesitás crear una sucursal', 'error');
        onClose();
        return;
      }
      const firstBranch = branchList[0];

      // Get rooms for first branch
      const rooms = await ownerAPI.getRooms(firstBranch.id);
      const roomList = rooms?.content || rooms || [];
      if (!Array.isArray(roomList) || roomList.length === 0) {
        showToast('Primero necesitás crear una sala en tu sucursal', 'error');
        onClose();
        return;
      }
      setRoomId(roomList[0].id);

      // Get professionals
      const profs = await ownerAPI.getProfessionals(companyId);
      const profList = profs?.content || profs || [];
      if (Array.isArray(profList) && profList.length > 0) {
        setProfessionalIds(profList.map(p => p.id));
      }

      // Get first service (for serviceId link)
      try {
        const { getServices } = await import('../../services/api/serviceAPI');
        const svcRes = await getServices();
        const svcList = svcRes?.data?.content || svcRes?.data || svcRes || [];
        if (Array.isArray(svcList) && svcList.length > 0) {
          setServiceId(svcList[0].id);
          // Set default duration from service
          if (svcList[0].durationMinutes) {
            setSlotDuration(svcList[0].durationMinutes);
          }
        }
      } catch {
        // Service is optional for slot generation
      }
    } catch (err) {
      showToast('Error al cargar datos del negocio', 'error');
    } finally {
      setLoading(false);
    }
  }, [companyId, onClose]);

  const toggleDay = (day) => {
    setSelectedDays(prev =>
      prev.includes(day) ? prev.filter(d => d !== day) : [...prev, day]
    );
  };

  const handleNext = async () => {
    if (step < 2) {
      setStep(step + 1);
    } else if (step === 2) {
      // Generate preview
      await generatePreview();
    }
  };

  const generatePreview = async () => {
    if (!roomId) return;
    setGeneratingPreview(true);
    try {
      const today = new Date();
      const validFrom = today.toISOString().split('T')[0];
      const endDate = new Date(today);
      endDate.setDate(endDate.getDate() + 30); // 30 days
      const validUntil = endDate.toISOString().split('T')[0];

      const payload = {
        professionalIds: professionalIds.length > 0 ? professionalIds : [],
        daysOfWeek: selectedDays,
        startTime: startTime + ':00',
        endTime: endTime + ':00',
        slotDurationMinutes: slotDuration,
        validFrom,
        validUntil,
        capacity,
        serviceId: serviceId || null,
        hasBreaks: false,
        breakDurationMinutes: 0,
        forceOverwrite: false,
      };

      const result = await ownerAPI.previewRoomAppointments(roomId, payload);
      setPreviewResult(result);
      setStep(3);
    } catch (err) {
      const msg = err?.message || 'Error al generar preview';
      showToast(msg, 'error');
    } finally {
      setGeneratingPreview(false);
    }
  };

  const handleGenerate = async () => {
    if (!roomId) return;
    setLoading(true);
    try {
      const today = new Date();
      const validFrom = today.toISOString().split('T')[0];
      const endDate = new Date(today);
      endDate.setDate(endDate.getDate() + 30);
      const validUntil = endDate.toISOString().split('T')[0];

      const payload = {
        professionalIds: professionalIds.length > 0 ? professionalIds : [],
        daysOfWeek: selectedDays,
        startTime: startTime + ':00',
        endTime: endTime + ':00',
        slotDurationMinutes: slotDuration,
        validFrom,
        validUntil,
        capacity,
        serviceId: serviceId || null,
        hasBreaks: false,
        breakDurationMinutes: 0,
        forceOverwrite: true,
        batchName: 'Quick Schedule Wizard',
      };

      const result = await ownerAPI.generateRoomAppointments(roomId, payload);
      const count = result?.appointmentsCreated || result?.totalCreated || 0;
      showToast(`Se generaron ${count} turnos disponibles`, 'success');
      onComplete?.();
      onClose();
    } catch (err) {
      const msg = err?.message || 'Error al generar turnos';
      showToast(msg, 'error');
    } finally {
      setLoading(false);
    }
  };

  const canProceed = () => {
    if (step === 0) return selectedDays.length > 0;
    if (step === 1) return startTime && endTime && startTime < endTime;
    if (step === 2) return slotDuration > 0 && capacity > 0;
    return true;
  };

  const selectedDaysLabel = WEEKDAYS
    .filter(d => selectedDays.includes(d.value))
    .map(d => d.full)
    .join(', ');

  const renderStep = () => {
    switch (step) {
      case 0:
        return (
          <div className="qswm-step">
            <h3 className="qswm-step-title">
              ¿Qué días atendés?
            </h3>
            <p className="qswm-step-hint">
              Seleccioná los días de la semana en los que querés tener turnos disponibles.
            </p>
            <div className="qswm-days-grid">
              {WEEKDAYS.map(day => (
                <button
                  key={day.value}
                  type="button"
                  onClick={() => toggleDay(day.value)}
                  className={`qswm-day-chip${selectedDays.includes(day.value) ? ' qswm-day-chip--active' : ''}`}
                >
                  <span className="qswm-day-chip__label">{day.label}</span>
                  <span className="qswm-day-chip__full">{day.full}</span>
                </button>
              ))}
            </div>
          </div>
        );

      case 1:
        return (
          <div className="qswm-step">
            <h3 className="qswm-step-title">
              ¿En qué horario?
            </h3>
            <p className="qswm-step-hint">
              Los turnos se generarán entre estas horas, de {selectedDaysLabel || 'los días seleccionados'}.
            </p>
            <div className="qswm-time-row">
              <div className="qswm-time-field">
                <label className="qswm-label">Desde</label>
                <input
                  type="time"
                  value={startTime}
                  onChange={(e) => setStartTime(e.target.value)}
                  className="qswm-time-input"
                />
              </div>
              <span className="qswm-time-sep">—</span>
              <div className="qswm-time-field">
                <label className="qswm-label">Hasta</label>
                <input
                  type="time"
                  value={endTime}
                  onChange={(e) => setEndTime(e.target.value)}
                  className="qswm-time-input"
                />
              </div>
            </div>
            {startTime >= endTime && (
              <p className="qswm-error-hint">
                La hora de fin debe ser posterior a la de inicio.
              </p>
            )}
          </div>
        );

      case 2:
        return (
          <div className="qswm-step">
            <h3 className="qswm-step-title">
              Duración y capacidad
            </h3>
            <p className="qswm-step-hint">
              ¿Cuánto dura cada turno? ¿Cuántas personas por turno?
            </p>
            <div className="qswm-field-group">
              <label className="qswm-label">Duración de cada turno</label>
              <div className="qswm-duration-grid">
                {DURATION_OPTIONS.map(opt => (
                  <button
                    key={opt.value}
                    type="button"
                    onClick={() => setSlotDuration(opt.value)}
                    className={`qswm-duration-chip${slotDuration === opt.value ? ' qswm-duration-chip--active' : ''}`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            </div>
            <div className="qswm-field-group">
              <label className="qswm-label">Personas por turno</label>
              <div className="qswm-capacity-row">
                <button
                  type="button"
                  onClick={() => setCapacity(Math.max(1, capacity - 1))}
                  className="qswm-capacity-btn"
                  disabled={capacity <= 1}
                >
                  -
                </button>
                <span className="qswm-capacity-value">{capacity}</span>
                <button
                  type="button"
                  onClick={() => setCapacity(Math.min(50, capacity + 1))}
                  className="qswm-capacity-btn"
                >
                  +
                </button>
              </div>
              <p className="qswm-capacity-hint">
                {capacity === 1 ? 'Turno individual (1 a 1)' : `Clase grupal (hasta ${capacity} personas)`}
              </p>
            </div>
          </div>
        );

      case 3:
        return (
          <div className="qswm-step">
            <h3 className="qswm-step-title">
              Confirmar y generar
            </h3>
            <div className="qswm-summary-box">
              <div className="qswm-summary-row">
                <span>Días:</span>
                <strong>{selectedDaysLabel}</strong>
              </div>
              <div className="qswm-summary-row">
                <span>Horario:</span>
                <strong>{startTime} — {endTime}</strong>
              </div>
              <div className="qswm-summary-row">
                <span>Duración:</span>
                <strong>{slotDuration} minutos</strong>
              </div>
              <div className="qswm-summary-row">
                <span>Capacidad:</span>
                <strong>{capacity} persona{capacity !== 1 ? 's' : ''}</strong>
              </div>
              <div className="qswm-summary-row">
                <span>Período:</span>
                <strong>Próximos 30 días</strong>
              </div>
              {previewResult && (
                <div className="qswm-preview-banner">
                  Se van a crear {previewResult.appointmentsCreated ?? previewResult.totalToCreate ?? '?'} turnos
                  {previewResult.conflicts > 0 && ` (${previewResult.conflicts} conflictos se resolverán automáticamente)`}
                </div>
              )}
            </div>
          </div>
        );

      default:
        return null;
    }
  };

  const stepLabels = ['Días', 'Horario', 'Duración', 'Confirmar'];

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Configurar horarios rápido"
      footer={
        <div className="qswm-footer">
          <div>
            {step > 0 && (
              <Button variant="secondary" onClick={() => setStep(step - 1)} disabled={loading}>
                Anterior
              </Button>
            )}
          </div>
          <div>
            {step < 3 ? (
              <Button onClick={handleNext} disabled={!canProceed() || generatingPreview}>
                {generatingPreview ? 'Calculando...' : 'Siguiente'}
              </Button>
            ) : (
              <Button onClick={handleGenerate} disabled={loading}>
                {loading ? 'Generando...' : 'Generar turnos'}
              </Button>
            )}
          </div>
        </div>
      }
    >
      {/* Step indicator */}
      <div className="qswm-step-indicator">
        {stepLabels.map((label, idx) => (
          <div
            key={label}
            className={`qswm-step-dot${idx === step ? ' qswm-step-dot--active' : idx < step ? ' qswm-step-dot--done' : ''}`}
          >
            <span className="qswm-step-num">{idx < step ? '' : idx + 1}</span>
            <span className="qswm-step-label">{label}</span>
          </div>
        ))}
      </div>

      {loading && step === 0 ? (
        <div className="qswm-loading">
          Cargando datos del negocio...
        </div>
      ) : (
        renderStep()
      )}
    </Modal>
  );
};

export default QuickScheduleWizard;
