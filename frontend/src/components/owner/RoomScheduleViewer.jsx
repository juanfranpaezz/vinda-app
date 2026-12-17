import React, { useState, useEffect, useMemo } from 'react';
import AdvancedCalendar from '../calendar/AdvancedCalendar';
import AppointmentDetailModal from './AppointmentDetailModal';
import RescheduleAppointmentModal from '../RescheduleAppointmentModal';
import { ownerAPI } from '../../services/api/ownerAPI';
import { ownerEmergencyAPI } from '../../services/api/ownerEmergencyAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './RoomScheduleViewer.css';
import { dateToWeekday, createLocalDate, formatLocalDate } from '../../utils/weekdayUtils';
import { calculateScheduleTimeRange } from '../../utils/calendarUtils';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';

/**
 * ARQUITECTURA SIMPLIFICADA: Visor de appointments directo desde BD.
 * Ya no genera slots desde templates, solo muestra appointments reales.
 */
const RoomScheduleViewer = ({ room }) => {

  // Estado para appointments (tanto AVAILABLE como reservados)
  const [realAppointments, setRealAppointments] = useState([]);
  const [loadingAppointments, setLoadingAppointments] = useState(true);
  const [assignedProfessionals, setAssignedProfessionals] = useState([]);
  const [loadingProfessionals, setLoadingProfessionals] = useState(true);
  
  // Estado para el modal de detalles
  const [selectedAppointment, setSelectedAppointment] = useState(null);
  const [showDetailModal, setShowDetailModal] = useState(false);
  const [rescheduleModalOpen, setRescheduleModalOpen] = useState(false);
  const [appointmentToReschedule, setAppointmentToReschedule] = useState(null);

  // Cargar appointments reales de la sala (3 meses)
  useEffect(() => {
    if (!room?.id) return;

    const fetchAppointments = async () => {
      setLoadingAppointments(true);
      try {
        const now = new Date();
        const start = new Date(now);
        start.setDate(1); // Inicio del mes
        const end = new Date(start);
        end.setMonth(end.getMonth() + 3); // 3 meses

        const startStr = start.toISOString().split('T')[0];
        const endStr = end.toISOString().split('T')[0];

        const appointments = await ownerAPI.getRoomAppointments(room.id, startStr, endStr);
        setRealAppointments(appointments || []);

      } catch (error) {
        logger.error('[RoomScheduleViewer] Error loading appointments', error);
        setRealAppointments([]);
      } finally {
        setLoadingAppointments(false);
      }
    };

    fetchAppointments();
  }, [room?.id]);

  // Cargar profesionales asignados
  useEffect(() => {
    if (!room?.id) return;

    const fetchProfessionals = async () => {
      setLoadingProfessionals(true);
      try {
        const professionals = await ownerAPI.getRoomAssignedProfessionals(room.id);
        setAssignedProfessionals(professionals || []);

      } catch (error) {
        logger.error('[RoomScheduleViewer] Error loading professionals', error);
        setAssignedProfessionals([]);
      } finally {
        setLoadingProfessionals(false);
      }
    };

    fetchProfessionals();
  }, [room?.id]);

  // ARQUITECTURA SIMPLIFICADA: Ya no necesitamos schedule desde templates
  // Los appointments tienen toda la info que necesitamos
  const schedule = useMemo(() => {
    // Crear schedule básico para todos los días (permite visualización correcta)
    const allDays = {};
    [1, 2, 3, 4, 5, 6, 7].forEach(day => {
      allDays[day] = { start: '00:00', end: '23:59' };
    });
    return allDays;
  }, []);

  // ARQUITECTURA SIMPLIFICADA: Mostrar appointments directamente
  // Ya no generamos slots desde templates, los appointments YA EXISTEN en BD
  const appointments = useMemo(() => {
    if (!realAppointments || realAppointments.length === 0) return [];
    
    // Mapear todos los appointments (tanto AVAILABLE como reservados con/sin capacidad)
    return realAppointments.map(apt => {
      //  FIX ERROR #16: Considerar capacidad grupal para isAvailable
      const isAvailable = apt.status === 'AVAILABLE' || 
                         (apt.status === 'CONFIRMED' && 
                          apt.currentParticipants < apt.maxCapacity);
      const isBooked = ['CONFIRMED', 'PENDING', 'IN_PROGRESS'].includes(apt.status);
      
      // Determinar nombres de profesionales a mostrar (#17: sin profesional = reserva de espacio)
      let professionalName = 'Reserva de espacio';
      if (apt.assignedProfessionalNames && apt.assignedProfessionalNames.length > 0) {
        professionalName = apt.assignedProfessionalNames.join(', ');
      } else if (apt.professionalName) {
        professionalName = apt.professionalName;
      }
      
      // Construir título con sala y sucursal
      const locationInfo = [];
      if (apt.roomName) locationInfo.push(apt.roomName);
      if (apt.branchName) locationInfo.push(apt.branchName);
      const locationText = locationInfo.length > 0 ? ` (${locationInfo.join(' - ')})` : '';
      
      return {
        id: `apt-${apt.id}`,
        appointmentId: apt.id, // ID real del appointment
        date: apt.date || (apt.startAt ? apt.startAt.split('T')[0] : null), // Usar campo date directo
        start: apt.startTime || (apt.startAt ? apt.startAt.split('T')[1]?.substring(0, 5) : null), // Usar campo startTime directo
        end: apt.endTime || (apt.endAt ? apt.endAt.split('T')[1]?.substring(0, 5) : null), // Usar campo endTime directo
        title: isAvailable 
          ? `Disponible${locationText}` 
          : `${apt.clientName || 'Reservado'}${locationText}`,
        client: apt.clientName || (isAvailable ? '-' : 'Sin nombre'),
        service: apt.notes || '',
        status: apt.status || 'AVAILABLE',
        professionalName,
        assignedProfessionalNames: apt.assignedProfessionalNames || [],
        roomName: apt.roomName,
        branchName: apt.branchName,
        // Pasar todos los datos del appointment para el modal
        fullData: apt
      };
    });
  }, [realAppointments]);

  /**
   * Click en slot del calendario.
   * 1. Busca en el array ya cargado (sin red).
   * 2. Si no tiene clientNames/maxCapacity, hace fetch individual para datos completos.
   * 3. Slots AVAILABLE: los ignora.
   */
  const handleSlotClick = async (slotData, type) => {
    // Ignorar slots disponibles sin reserva
    if (type === 'available' || slotData.isAvailable) return;

    const appointmentId = slotData.appointmentId || parseInt(slotData.id?.replace('apt-', ''));
    const localAppointment = realAppointments.find(apt => apt.id === appointmentId);

    // companyId del contexto de esta sala (siempre conocido por el owner)
    const contextCompanyId = room?.companyId ?? room?.company?.id ?? room?.branch?.companyId;

    const baseData = localAppointment
      ? { ...localAppointment, start: slotData.start, end: slotData.end, professionals: slotData.assignedProfessionalNames || [], companyId: localAppointment.companyId ?? contextCompanyId }
      : { ...slotData, roomNumber: slotData.roomName, companyId: slotData.companyId ?? contextCompanyId };

    // Si el DTO ya trae clientNames o maxCapacity, mostrar directamente
    if (localAppointment && (localAppointment.clientNames?.length > 0 || localAppointment.maxCapacity != null)) {
      setSelectedAppointment(baseData);
      setShowDetailModal(true);
      return;
    }

    // Fetch individual para garantizar datos completos
    if (appointmentId) {
      try {
        // Usar ownerAPI (GET /api/appointments/{id}) — funciona para OWNER/SUPERVISOR/PROFESSIONAL
        const full = await ownerAPI.getAppointmentById(appointmentId);
        setSelectedAppointment({
          ...full,
          start: full.startTime,
          end: full.endTime,
          roomNumber: full.roomName,
          professionals: slotData.assignedProfessionalNames || [],
          companyId: full.companyId ?? contextCompanyId,
        });
        setShowDetailModal(true);
        return;
      } catch (err) {
        logger.warn('[RoomScheduleViewer] fetch individual falló, usando datos locales', null, err);
      }
    }

    // Fallback: datos del slot local (con companyId inyectado)
    if (baseData) {
      setSelectedAppointment(baseData);
      setShowDetailModal(true);
    }
  };

  const handleCloseModal = () => {
    setShowDetailModal(false);
    setSelectedAppointment(null);
  };

  // ARQUITECTURA SIMPLIFICADA: Mostrar loading solo mientras carga appointments
  if (loadingAppointments) {
    return (
      <div className="schedule-viewer-loading">
        <LoadingSpinnerBlock minHeight="200px" />
      </div>
    );
  }

  // Si no hay appointments, mostrar mensaje vacío
  if (!realAppointments || realAppointments.length === 0) {
    return (
      <div className="schedule-viewer-empty">
        <p className="empty-icon"></p>
        <p className="empty-title">No hay horarios configurados</p>
        <p className="empty-subtitle">
          Andá a la pestaña "Agregar Horarios" para configurar los horarios de esta sala
        </p>
      </div>
    );
  }

  return (
    <div className="room-schedule-viewer" style={{ height: '100%', display: 'flex', flexDirection: 'column' }}>
      <div style={{ flex: 1, minHeight: 0, position: 'relative' }}>
        <AdvancedCalendar
          appointments={appointments}
          schedule={schedule}
          startHour={(() => {
            const range = calculateScheduleTimeRange(schedule, realAppointments);
            return range.startHour;
          })()}
          endHour={(() => {
            const range = calculateScheduleTimeRange(schedule, realAppointments);
            return range.endHour;
          })()}
          defaultView="week"
          canCreate={false}
          canEdit={false}
          canDelete={false}
          showToolbar={true}
          showModal={false}
          containerHeight="100%"
          storageKeyPrefix={`room_${room?.id}_view_`}
          onSlotClick={handleSlotClick}
          viewContext="room"
        />
      </div>
      
      {/* Modal de detalles — owner ve datos de clientes */}
      {showDetailModal && selectedAppointment && (
        <AppointmentDetailModal
          appointment={selectedAppointment}
          viewerRole="owner"
          onClose={handleCloseModal}
          onEdit={null}
          onCancel={null}
          onReschedule={(apt) => {
            setAppointmentToReschedule(apt);
            setShowDetailModal(false);
            setRescheduleModalOpen(true);
          }}
        />
      )}

      {rescheduleModalOpen && appointmentToReschedule && (
        <RescheduleAppointmentModal
          isOpen={rescheduleModalOpen}
          onClose={() => { setRescheduleModalOpen(false); setAppointmentToReschedule(null); }}
          onSave={async (data) => {
            try {
              await ownerEmergencyAPI.rescheduleAppointment(
                appointmentToReschedule.companyId,
                appointmentToReschedule.id,
                { startAt: data.startAt, endAt: data.endAt, modality: data.modality }
              );
              showToast('Turno reprogramado. No se aplica penalización al cliente.', 'success');
              setRescheduleModalOpen(false);
              setAppointmentToReschedule(null);
              setShowDetailModal(false);
              if (room?.id) {
                const now = new Date();
                const start = new Date(now);
                start.setDate(1);
                const end = new Date(start);
                end.setMonth(end.getMonth() + 3);
                const appointments = await ownerAPI.getRoomAppointments(room.id, start.toISOString().split('T')[0], end.toISOString().split('T')[0]);
                setRealAppointments(appointments || []);
              }
            } catch (err) {
              showToast(err.message || 'Error al reprogramar', 'error');
            }
          }}
          appointment={appointmentToReschedule}
          professionalId={appointmentToReschedule.professionalId}
        />
      )}
    </div>
  );
};

export default RoomScheduleViewer;
