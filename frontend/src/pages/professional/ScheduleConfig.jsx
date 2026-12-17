import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useProfessional } from '../../state/ProfessionalContext';
import { useAuth } from '../../state/AuthContext';
import Button from '../../components/ui/Button';
import Card from '../../components/ui/Card';
import Input from '../../components/ui/Input';
import Select from '../../components/ui/Select';
import ProfessionalScheduleHeader from '../../components/ProfessionalScheduleHeader';
import AppointmentFormModal from '../../components/AppointmentFormModal';
import ScheduleExceptionModal from '../../components/ScheduleExceptionModal';
import { getWeekdayName } from '../../utils/dateUtils';
import { showToast } from '../../utils/showToast';
import './ScheduleConfig.css';

const ScheduleConfig = () => {
  const navigate = useNavigate();
  const { schedule, updateSchedule, profile, updateMinHours, clients, addScheduleException, addAppointment, loadAppointments } = useProfessional();
  const { user } = useAuth();
  const [scheduleBlocks, setScheduleBlocks] = useState([]);
  const [defaultSlotMinutes, setDefaultSlotMinutes] = useState(45);
  const [minHoursBeforeChange, setMinHoursBeforeChange] = useState(24);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [isExceptionModalOpen, setIsExceptionModalOpen] = useState(false);
  const [exceptionType, setExceptionType] = useState('EXTRA_OPEN');
  const [selectedSlot, setSelectedSlot] = useState(null);

  useEffect(() => {
    // Inicializar con horarios existentes o vacío
    if (schedule.length > 0) {
      setScheduleBlocks(schedule);
    } else {
      // Inicializar con días de la semana vacíos
      const initialBlocks = [];
      for (let i = 1; i <= 7; i++) {
        initialBlocks.push({
          weekday: i,
          startTime: '',
          endTime: '',
          isActive: false,
        });
      }
      setScheduleBlocks(initialBlocks);
    }
  }, [schedule]);

  useEffect(() => {
    if (profile?.minHoursBeforeChangeOrCancel) {
      setMinHoursBeforeChange(profile.minHoursBeforeChangeOrCancel);
    }
    if (profile?.defaultSlotMinutes) {
      setDefaultSlotMinutes(profile.defaultSlotMinutes);
    }
  }, [profile]);

  const handleDayToggle = (weekday) => {
    setScheduleBlocks((prev) =>
      prev.map((block) =>
        block.weekday === weekday
          ? { ...block, isActive: !block.isActive }
          : block
      )
    );
  };

  const handleTimeChange = (weekday, field, value) => {
    setScheduleBlocks((prev) =>
      prev.map((block) =>
        block.weekday === weekday ? { ...block, [field]: value } : block
      )
    );
  };

  const handleAddTimeBlock = (weekday) => {
    // Agregar un segundo bloque de horario para el mismo día
    const existingBlock = scheduleBlocks.find((b) => b.weekday === weekday);
    if (existingBlock && existingBlock.startTime && existingBlock.endTime) {
      setScheduleBlocks((prev) => [
        ...prev,
        {
          weekday,
          startTime: '',
          endTime: '',
          isActive: true,
        },
      ]);
    }
  };

  const handleSave = async () => {
    // Validar que todos los bloques activos tengan horarios
    const activeBlocks = Array.isArray(scheduleBlocks)
      ? scheduleBlocks.filter((b) => b.isActive)
      : [];
    const invalidBlocks = activeBlocks.filter(
      (b) => !b.startTime || !b.endTime || b.startTime >= b.endTime
    );

    if (invalidBlocks.length > 0) {
      showToast('Por favor, completa todos los horarios correctamente', 'error');
      return;
    }

    try {
      await updateSchedule(activeBlocks);
      if (minHoursBeforeChange !== profile?.minHoursBeforeChangeOrCancel) {
        await updateMinHours(minHoursBeforeChange);
      }
      showToast('Horarios guardados correctamente', 'success');
      navigate('/professional/schedule');
    } catch (error) {
      showToast('Error al guardar horarios: ' + (error.message || 'Error desconocido'), 'error');
    }
  };

  const getDayBlocks = (weekday) => {
    return Array.isArray(scheduleBlocks)
      ? scheduleBlocks.filter((b) => b.weekday === weekday)
      : [];
  };

  const handleCreateAppointment = async (appointmentData) => {
    try {
      await addAppointment(appointmentData);
      await loadAppointments();
      showToast('Turno creado exitosamente. Se ha enviado un email con los detalles.', 'success');
      setIsModalOpen(false);
      setSelectedSlot(null);
    } catch (error) {
      showToast('Error al crear turno: ' + (error.message || 'Error desconocido'), 'error');
    }
  };

  const handleCreateException = async (exceptionData) => {
    try {
      await addScheduleException(exceptionData);
      showToast('Excepción de horario creada exitosamente', 'success');
      setIsExceptionModalOpen(false);
    } catch (error) {
      showToast('Error al crear excepción: ' + (error.message || 'Error desconocido'), 'error');
    }
  };

  const containerStyle = {
    maxWidth: '1000px',
    margin: '0 auto',
    padding: '2rem 1rem',
  };

  const titleStyle = {
    fontSize: '1.75rem',
    fontWeight: '700',
    // B-02 fix: '#000000' hardcoded roto en dark mode → var(--color-text).
    color: 'var(--color-text)',
    marginBottom: '2rem',
    textTransform: 'uppercase',
    letterSpacing: '1px',
  };

  const settingsCardStyle = {
    marginBottom: '2rem',
  };

  const daysGridStyle = {
    display: 'grid',
    gap: '1rem',
    marginBottom: '2rem',
  };

  const dayCardStyle = {
    // B-02 fix: '#e5e5e5' y '#ffffff' hardcoded → tokens canónicos del design system.
    // En dark mode '#ffffff' produce texto negro sobre fondo oscuro — página visualmente rota.
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-md)',
    padding: '1.5rem',
    backgroundColor: 'var(--color-surface)',
  };

  const dayHeaderStyle = {
    display: 'flex',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: '1rem',
  };

  const checkboxLabelStyle = {
    display: 'flex',
    alignItems: 'center',
    gap: '0.75rem',
    cursor: 'pointer',
    fontSize: '0.875rem',
    fontWeight: '500',
    // B-02 fix: '#000000' hardcoded → var(--color-text).
    color: 'var(--color-text)',
  };

  const timeBlockStyle = {
    display: 'flex',
    alignItems: 'center',
    gap: '1rem',
    marginBottom: '0.75rem',
  };

  const actionsStyle = {
    display: 'flex',
    gap: '0.75rem',
    justifyContent: 'flex-end',
  };

  return (
    <div style={containerStyle}>
      <ProfessionalScheduleHeader
        onAddException={() => {
          setExceptionType('EXTRA_OPEN');
          setIsExceptionModalOpen(true);
        }}
        onBlockSchedule={() => {
          setExceptionType('BLOCKED');
          setIsExceptionModalOpen(true);
        }}
        onCreateAppointment={() => setIsModalOpen(true)}
        showConfigButton={false}
      />
      
      <h1 style={titleStyle}>Configuración de Horarios</h1>

      <Card title="Configuración General" style={settingsCardStyle}>
        <Select
          label="Duración estándar de turnos"
          name="defaultSlotMinutes"
          value={defaultSlotMinutes}
          onChange={(e) => setDefaultSlotMinutes(parseInt(e.target.value))}
          options={[
            { value: 30, label: '30 minutos' },
            { value: 45, label: '45 minutos' },
            { value: 60, label: '60 minutos' },
          ]}
        />

        <Input
          label="Horas mínimas antes de cambio o cancelación"
          type="number"
          name="minHours"
          value={minHoursBeforeChange}
          onChange={(e) => setMinHoursBeforeChange(parseInt(e.target.value) || 24)}
          min="1"
          max="168"
        />
        <p className="sc-hint">
          Los pacientes no podrán reagendar o cancelar sus turnos si quedan menos horas que este valor.
        </p>
      </Card>

      <div style={daysGridStyle}>
        {[1, 2, 3, 4, 5, 6, 7].map((weekday) => {
          const dayBlocks = getDayBlocks(weekday);
          const hasActiveBlock = dayBlocks.some((b) => b.isActive);

          return (
            <Card key={weekday}>
              <div style={dayHeaderStyle}>
                <label style={checkboxLabelStyle}>
                  <input
                    type="checkbox"
                    checked={hasActiveBlock}
                    onChange={() => handleDayToggle(weekday)}
                    className="sc-checkbox"
                  />
                  <span>{getWeekdayName(weekday)}</span>
                </label>
                {hasActiveBlock && (
                  <Button
                    variant="secondary"
                    onClick={() => handleAddTimeBlock(weekday)}
                  >
                    + Agregar otro bloque
                  </Button>
                )}
              </div>

              {dayBlocks.map((block, index) => (
                <div key={index} style={timeBlockStyle}>
                  <div className="sc-flex-1">
                    <Input
                      label="Desde"
                      type="time"
                      value={block.startTime}
                      onChange={(e) => handleTimeChange(weekday, 'startTime', e.target.value)}
                      disabled={!block.isActive}
                    />
                  </div>
                  <div className="sc-flex-1">
                    <Input
                      label="Hasta"
                      type="time"
                      value={block.endTime}
                      onChange={(e) => handleTimeChange(weekday, 'endTime', e.target.value)}
                      disabled={!block.isActive}
                    />
                  </div>
                </div>
              ))}
            </Card>
          );
        })}
      </div>

      <div style={actionsStyle}>
        <Button variant="secondary" onClick={() => navigate('/professional/schedule')}>
          Cancelar
        </Button>
        <Button onClick={handleSave}>
          Guardar Horarios
        </Button>
      </div>

      <AppointmentFormModal
        isOpen={isModalOpen}
        onClose={() => {
          setIsModalOpen(false);
          setSelectedSlot(null);
        }}
        onSubmit={handleCreateAppointment}
        clients={clients}
        selectedDate={selectedSlot?.date}
        selectedStartTime={selectedSlot?.startTime}
        professionalId={user?.professionalId}
        defaultSlotMinutes={profile?.defaultSlotMinutes || 45}
      />

      <ScheduleExceptionModal
        isOpen={isExceptionModalOpen}
        onClose={() => setIsExceptionModalOpen(false)}
        onSave={handleCreateException}
        date={new Date().toISOString().split('T')[0]}
        type={exceptionType}
      />
    </div>
  );
};

export default ScheduleConfig;
