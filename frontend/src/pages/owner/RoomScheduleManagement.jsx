import React, { useState, useEffect } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { ownerAPI } from '../../services/api/ownerAPI';
import Button from '../../components/ui/Button';
import Card from '../../components/ui/Card';
import Input from '../../components/ui/Input';
import Select from '../../components/ui/Select';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { getWeekdayName } from '../../utils/dateUtils';
import logger from '../../utils/logger';
import './RoomScheduleManagement.css';

const RoomScheduleManagement = () => {
  const { branchId, roomId } = useParams();
  const navigate = useNavigate();
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [room, setRoom] = useState(null);
  const [schedules, setSchedules] = useState([]);
  const [professionals, setProfessionals] = useState([]);
  const [assignments, setAssignments] = useState([]);
  const [scheduleBlocks, setScheduleBlocks] = useState([]);
  const [defaultSlotMinutes, setDefaultSlotMinutes] = useState(45);

  useEffect(() => {
    loadData();
  }, [branchId, roomId]);

  const loadData = async () => {
    try {
      setLoading(true);
      
      // Cargar sala (asumiendo que hay endpoint o lo tenemos en caché)
      // Por ahora simulamos
      setRoom({ id: roomId, name: `Sala ${roomId}`, branchId });
      
      // Cargar horarios de la sala
      const schedulesData = await ownerAPI.getRoomSchedules(roomId);
      setSchedules(schedulesData || []);
      
      // Cargar profesionales de la empresa
      const professionalsData = await ownerAPI.getProfessionals();
      setProfessionals(professionalsData || []);
      
      // Cargar asignaciones de profesionales a esta sala
      const assignmentsData = await ownerAPI.getProfessionalRoomAssignments(roomId);
      setAssignments(assignmentsData || []);
      
      // Inicializar bloques de horario
      if (schedulesData && schedulesData.length > 0) {
        setScheduleBlocks(schedulesData.map(s => ({
          id: s.id,
          weekday: s.weekday,
          startTime: s.startTime,
          endTime: s.endTime,
          isActive: true,
        })));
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
      
      if (schedulesData && schedulesData.length > 0 && schedulesData[0].slotMinutes) {
        setDefaultSlotMinutes(schedulesData[0].slotMinutes);
      }
    } catch (error) {
      logger.error('Error cargando datos', error);
      showToast('Error al cargar datos de la sala', 'error');
    } finally {
      setLoading(false);
    }
  };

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
    const activeBlocks = scheduleBlocks.filter((b) => b.isActive);
    const invalidBlocks = activeBlocks.filter(
      (b) => !b.startTime || !b.endTime || b.startTime >= b.endTime
    );

    if (invalidBlocks.length > 0) {
      showToast('Por favor, completa todos los horarios correctamente', 'error');
      return;
    }

    try {
      setSaving(true);
      
      // Eliminar horarios existentes
      for (const schedule of schedules) {
        await ownerAPI.deleteRoomSchedule(roomId, schedule.id);
      }
      
      // Crear nuevos horarios
      for (const block of activeBlocks) {
        await ownerAPI.createRoomSchedule(roomId, {
          weekday: block.weekday,
          startTime: block.startTime,
          endTime: block.endTime,
          slotMinutes: defaultSlotMinutes,
        });
      }
      
      showToast('Horarios de sala guardados correctamente', 'success');
      await loadData();
    } catch (error) {
      logger.error('Error guardando horarios', error);
      showToast('Error al guardar horarios: ' + (error.message || 'Error desconocido'), 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleAssignProfessional = async (professionalId) => {
    if (!professionalId) return;
    
    try {
      await ownerAPI.assignProfessionalToRoom(roomId, {
        professionalId: parseInt(professionalId),
      });
      showToast('Profesional asignado correctamente', 'success');
      await loadData();
    } catch (error) {
      logger.error('Error asignando profesional', error);
      showToast('Error al asignar profesional: ' + (error.message || 'Error desconocido'), 'error');
    }
  };

  const handleRemoveAssignment = async (assignmentId) => {
    try {
      await ownerAPI.removeProfessionalFromRoom(roomId, assignmentId);
      showToast('Profesional removido de la sala', 'success');
      await loadData();
    } catch (error) {
      logger.error('Error removiendo asignación', error);
      showToast('Error al remover profesional: ' + (error.message || 'Error desconocido'), 'error');
    }
  };

  const getDayBlocks = (weekday) => {
    return scheduleBlocks.filter((b) => b.weekday === weekday);
  };

  const getUnassignedProfessionals = () => {
    const assignedIds = new Set(assignments.map(a => a.professionalId || a.professional?.id));
    return professionals.filter(p => !assignedIds.has(p.id));
  };

  if (loading) {
    return (
      <div className="rsm-loading">
        <LoadingSpinner />
      </div>
    );
  }

  return (
    <div className="rsm-page">
      <Button
        variant="secondary"
        onClick={() => navigate('/owner/branches')}
        className="rsm-btn--mb"
      >
        ← Volver a Sucursales
      </Button>

      <h1 className="rsm-title">
        Horarios de {room?.name || 'Sala'}
      </h1>

      <Card title="Configuración General" className="rsm-card--mb">
        <Select
          label="Duración estándar de turnos"
          name="defaultSlotMinutes"
          value={defaultSlotMinutes}
          onChange={(e) => setDefaultSlotMinutes(parseInt(e.target.value))}
          options={[
            { value: 30, label: '30 minutos' },
            { value: 45, label: '45 minutos' },
            { value: 60, label: '60 minutos' },
            { value: 90, label: '90 minutos' },
          ]}
        />
      </Card>

      <h2 className="rsm-section-title">Horarios de Atención</h2>

      <div className="rsm-days-grid">
        {[1, 2, 3, 4, 5, 6, 7].map((weekday) => {
          const dayBlocks = getDayBlocks(weekday);
          const hasActiveBlock = dayBlocks.some((b) => b.isActive);

          return (
            <Card key={weekday}>
              <div className="rsm-day-header">
                <label className="rsm-checkbox-label">
                  <input
                    type="checkbox"
                    checked={hasActiveBlock}
                    onChange={() => handleDayToggle(weekday)}
                    className="rsm-checkbox"
                  />
                  <span>{getWeekdayName(weekday)}</span>
                </label>
                {hasActiveBlock && (
                  <Button
                    variant="secondary"
                    onClick={() => handleAddTimeBlock(weekday)}
                  >
                    + Agregar bloque
                  </Button>
                )}
              </div>

              {dayBlocks.map((block, index) => (
                <div key={index} className="rsm-time-block">
                  <div className="rsm-time-col">
                    <Input
                      label="Desde"
                      type="time"
                      value={block.startTime}
                      onChange={(e) => handleTimeChange(weekday, 'startTime', e.target.value)}
                      disabled={!block.isActive}
                    />
                  </div>
                  <div className="rsm-time-col">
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

      <h2 className="rsm-section-title">Profesionales Asignados</h2>

      <Card className="rsm-card--mb">
        {assignments.length > 0 ? (
          <div>
            {assignments.map((assignment) => (
              <div key={assignment.id} className="rsm-assignment-item">
                <span className="rsm-assignment-name">
                  {assignment.professional?.fullName || assignment.professionalName || 'Profesional'}
                </span>
                <Button
                  variant="secondary"
                  onClick={() => handleRemoveAssignment(assignment.id)}
                  className="rsm-btn--xs"
                >
                  Remover
                </Button>
              </div>
            ))}
          </div>
        ) : (
          <p className="rsm-empty-msg">
            No hay profesionales asignados a esta sala
          </p>
        )}

        {getUnassignedProfessionals().length > 0 && (
          <div className="rsm-assign-wrap">
            <Select
              label="Asignar profesional"
              name="newProfessional"
              value=""
              onChange={(e) => handleAssignProfessional(e.target.value)}
              options={[
                { value: '', label: '-- Seleccionar profesional --' },
                ...getUnassignedProfessionals().map(p => ({
                  value: p.id,
                  label: p.fullName || p.name,
                }))
              ]}
            />
          </div>
        )}
      </Card>

      <div className="rsm-actions">
        <Button 
          variant="secondary" 
          onClick={() => navigate('/owner/branches')}
          disabled={saving}
        >
          Cancelar
        </Button>
        <Button 
          onClick={handleSave}
          disabled={saving}
        >
          {saving ? 'Guardando...' : 'Guardar Horarios'}
        </Button>
      </div>
    </div>
  );
};

export default RoomScheduleManagement;

