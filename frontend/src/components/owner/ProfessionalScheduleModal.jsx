import React, { useState, useEffect, useMemo, useCallback } from 'react';
import AdvancedCalendar from '../calendar/AdvancedCalendar';
import AppointmentDetailModal from './AppointmentDetailModal';
import { getOwnerProfessionalSchedules } from '../../services/api/scheduleAPI';
import { professionalAPI } from '../../services/api/professionalAPI';
import { ownerAPI } from '../../services/api/ownerAPI';
import logger from '../../utils/logger';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './Modal.css';
import './ProfessionalScheduleModal.css';

/**
 * Modal NUEVO para ver horarios de un profesional.
 * 
 * ARQUITECTURA SIMPLE (copiada de RoomScheduleModal):
 * 1. Llamar al endpoint: /api/owner/companies/{companyId}/professionals/{profId}/schedules
 * 2. Backend retorna: CompleteProfessionalScheduleDTO[] con appointments ya procesados
 * 3. Extraer appointments directamente
 * 4. Mostrar en AdvancedCalendar (MISMO que sala)
 */
const ProfessionalScheduleModalNew = ({ 
  isOpen, 
  onClose, 
  professionalId, 
  professionalName, 
  companyId,
  refreshKey = 0  //  Agregar refreshKey para forzar recarga
}) => {
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [scheduleData, setScheduleData] = useState(null); // CompleteProfessionalScheduleDTO
  
  //  Estado para modal de detalles
  const [selectedAppointment, setSelectedAppointment] = useState(null);
  const [showDetailModal, setShowDetailModal] = useState(false);

  // Calcular rango de fechas (1 mes atrás, 2 meses adelante)
  const dateRange = useMemo(() => {
    const today = new Date();
    const startDate = new Date(today);
    startDate.setMonth(today.getMonth() - 1);
    
    const endDate = new Date(today);
    endDate.setMonth(today.getMonth() + 2);

    return {
      startDate: startDate.toISOString().split('T')[0],
      endDate: endDate.toISOString().split('T')[0],
    };
  }, []);

  // Cargar datos cuando se abre el modal O cuando cambia refreshKey
  useEffect(() => {
    if (isOpen && professionalId && companyId) {
      loadSchedules();
    } else if (!isOpen) {
      // Reset al cerrar
      setScheduleData(null);
      setError(null);
    }
  }, [isOpen, professionalId, companyId, refreshKey]); //  Agregar refreshKey

  const loadSchedules = async () => {
    setLoading(true);
    setError(null);

    try {

      //  Llamar al endpoint correcto
      const data = await getOwnerProfessionalSchedules(
        companyId,
        professionalId,
        {
          startDate: dateRange.startDate,
          endDate: dateRange.endDate
        }
      );


      // data es un array con un solo elemento (la empresa)
      if (Array.isArray(data) && data.length > 0) {
        setScheduleData(data[0]); // Guardar el primer elemento
      } else {
        setScheduleData(null);
      }
    } catch (err) {
      logger.error('[ProfessionalScheduleModal] Error loading schedules', err);
      setError(err.message || 'Error al cargar horarios');
    } finally {
      setLoading(false);
    }
  };

  //  EXTRAER APPOINTMENTS DIRECTAMENTE (igual que sala)
  const appointments = useMemo(() => {
    if (!scheduleData) {
      return [];
    }

    // scheduleData tiene: { professionalSchedules, roomScheduleAssignments, appointments, company }
    const rawAppointments = scheduleData.appointments || [];

    // Mapear a formato del calendario (IGUAL que RoomScheduleViewer)
    const mapped = rawAppointments.map(apt => {
      const isAvailable = apt.status === 'AVAILABLE';
      const companyColor = scheduleData.company?.color || '#0f3a5a';

      //  EXTRAER date, startTime, endTime de los campos correctos
      // El backend ahora envía estos campos directamente
      const date = apt.date; // yyyy-MM-dd
      const startTime = apt.startTime; // HH:mm:ss -> necesitamos solo HH:mm
      const endTime = apt.endTime;     // HH:mm:ss -> necesitamos solo HH:mm

      // Convertir LocalTime a string HH:mm (por si viene como objeto)
      const formatTime = (time) => {
        if (!time) return null;
        if (typeof time === 'string') {
          return time.substring(0, 5); // "09:00:00" -> "09:00"
        }
        return time; // Ya es string corto
      };

      const start = formatTime(startTime);
      const end = formatTime(endTime);

      //  Construir título con sala y sucursal
      const locationInfo = [];
      if (apt.roomName) locationInfo.push(apt.roomName);
      if (apt.branchName) locationInfo.push(apt.branchName);
      const locationText = locationInfo.length > 0 ? ` (${locationInfo.join(' - ')})` : '';


      return {
        id: `apt-${apt.id}`,
        appointmentId: apt.id,
        date: date,
        start: start,
        end: end,
        startAt: `${date}T${start}:00`,
        endAt: `${date}T${end}:00`,
        title: isAvailable 
          ? `Disponible${locationText}` 
          : `${apt.clientName || 'Ocupado'}${locationText}`,
        client: isAvailable ? 'Disponible' : apt.clientName || 'Cliente',
        service: locationText || apt.roomName || 'Sin sala',
        status: apt.status || 'AVAILABLE',
        professionalName: apt.professionalName,
        color: companyColor,
        //  SIN OPACITY - Todos se ven sólidos como en sala
        isAvailable: isAvailable,
        companyId: scheduleData.company?.id,
        companyName: scheduleData.company?.name,
        roomId: apt.roomId,
        roomName: apt.roomName,
        branchName: apt.branchName,
        //  CRÍTICO: Preservar TODOS los campos del appointment completo y re-aplicar los mapeados
        ...apt,
        ...{
          id: `apt-${apt.id}`,
          appointmentId: apt.id,
          date: date,
          start: start,
          end: end,
        },
      };
    });

    return mapped;
  }, [scheduleData]);

  //  GENERAR AVAILABILITY (permitir ver todo el calendario)
  const schedule = useMemo(() => {
    if (!scheduleData || !appointments || appointments.length === 0) {
      return {};
    }

    // Permitir ver todo el rango (lunes a domingo, 00:00-23:59)
    return {
      1: { start: '00:00', end: '23:59' }, // MONDAY
      2: { start: '00:00', end: '23:59' }, // TUESDAY
      3: { start: '00:00', end: '23:59' }, // WEDNESDAY
      4: { start: '00:00', end: '23:59' }, // THURSDAY
      5: { start: '00:00', end: '23:59' }, // FRIDAY
      6: { start: '00:00', end: '23:59' }, // SATURDAY
      7: { start: '00:00', end: '23:59' }, // SUNDAY
    };
  }, [scheduleData, appointments]);
  
  /**
   * Click en slot del calendario.
   * 1. Primero busca en el DTO ya cargado (rápido, sin red).
   * 2. Si el DTO no trae clientNames/maxCapacity, hace fetch individual para tener datos completos.
   * 3. Slots AVAILABLE: los ignora (no hay datos de clientes para mostrar).
   */
  const handleSlotClick = useCallback(async (slotData, type) => {
    // Ignorar slots disponibles sin reserva
    if (type === 'available' || slotData.isAvailable) return;

    const appointmentId = slotData.appointmentId || parseInt(slotData.id?.replace('apt-', ''));
    const rawAppointments = scheduleData?.appointments || [];
    const localAppointment = rawAppointments.find(apt => apt.id === appointmentId);

    // Datos base del slot (para mostrar algo inmediato mientras carga)
    const baseData = localAppointment
      ? { ...localAppointment, start: localAppointment.startTime, end: localAppointment.endTime, roomNumber: localAppointment.roomName }
      : { ...slotData, roomNumber: slotData.roomName };

    // companyId del contexto de este modal (siempre conocido)
    const contextCompanyId = scheduleData?.company?.id;

    // Si el DTO ya tiene clientNames, mostrar directamente (enriquecido con companyId)
    if (localAppointment && (localAppointment.clientNames?.length > 0 || localAppointment.maxCapacity != null)) {
      setSelectedAppointment({ ...baseData, companyId: contextCompanyId });
      setShowDetailModal(true);
      return;
    }

    // Fetch individual para garantizar datos completos (clientNames, maxCapacity, currentParticipants)
    if (appointmentId) {
      try {
        // Usar ownerAPI (GET /api/appointments/{id}) — funciona para OWNER/SUPERVISOR/PROFESSIONAL
        const full = await ownerAPI.getAppointmentById(appointmentId);
        setSelectedAppointment({
          ...full,
          start: full.startTime,
          end: full.endTime,
          roomNumber: full.roomName,
          companyId: full.companyId ?? contextCompanyId,
        });
        setShowDetailModal(true);
        return;
      } catch (err) {
        logger.warn('[ProfessionalScheduleModal] fetch individual falló, usando datos locales', null, err);
      }
    }

    // Fallback: lo que tenemos del slot local (con companyId inyectado)
    if (baseData) {
      setSelectedAppointment({ ...baseData, companyId: contextCompanyId });
      setShowDetailModal(true);
    }
  }, [scheduleData]);
  
  const handleCloseModal = useCallback(() => {
    setShowDetailModal(false);
    setSelectedAppointment(null);
  }, []);

  // No renderizar si no está abierto
  if (!isOpen) return null;

  const companyInfo = scheduleData?.company;

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div
        className="modal-content professional-schedule-modal"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="modal-header">
          <div>
            <h2 className="modal-title">Horarios Completos</h2>
            <p className="modal-subtitle">{professionalName}</p>
            {companyInfo && (
              <span
                className="psm-company-badge"
                style={{ backgroundColor: companyInfo.color || '#0f3a5a' }}
              >
                {companyInfo.name}
              </span>
            )}
          </div>
          <button className="modal-close-btn" onClick={onClose}>×</button>
        </div>

        {/* Body */}
        <div className="modal-body psm-modal-body">
          {loading ? (
            <div className="psm-center-state">
              <LoadingSpinnerBlock size="lg" minHeight="200px" padding="1rem" />
            </div>
          ) : error ? (
            <div className="psm-error-state">
              <p> {error}</p>
              <button className="btn btn-primary" onClick={loadSchedules}>Reintentar</button>
            </div>
          ) : !scheduleData ? (
            <div className="psm-empty-state">
              <p>No hay datos disponibles</p>
            </div>
          ) : (
            <>
              {/* Leyenda */}
              <div className="psm-legend-bar">
                <div className="psm-legend-item">
                  <div
                    className="psm-legend-swatch psm-legend-swatch--available"
                    style={{ backgroundColor: companyInfo?.color || '#0f3a5a' }}
                  />
                  <span>Disponible</span>
                </div>
                <div className="psm-legend-item">
                  <div
                    className="psm-legend-swatch"
                    style={{ backgroundColor: companyInfo?.color || '#0f3a5a' }}
                  />
                  <span>Ocupado</span>
                </div>
                <div className="psm-legend-count">Total: {appointments.length} turnos</div>
              </div>

              {/* Calendario */}
              <div className="psm-calendar-wrap">
                <AdvancedCalendar
                  appointments={appointments}
                  schedule={schedule}
                  defaultView="week"
                  canCreate={false}
                  canEdit={false}
                  canDelete={false}
                  showToolbar={true}
                  showModal={false}
                  containerHeight="100%"
                  storageKeyPrefix={`owner_prof_${professionalId}_`}
                  onSlotClick={handleSlotClick}
                  viewContext="professional"
                />
              </div>
            </>
          )}
        </div>

        {/* Footer */}
        {!loading && (
          <div className="modal-footer">
            <button className="btn btn-secondary" onClick={onClose}>
              Cerrar
            </button>
          </div>
        )}
      </div>
      
      {/* Modal de detalles — owner ve datos de clientes */}
      {showDetailModal && selectedAppointment && (
        <AppointmentDetailModal
          appointment={selectedAppointment}
          viewerRole="owner"
          onClose={handleCloseModal}
          onEdit={null}
          onCancel={null}
        />
      )}
    </div>
  );
};

export default ProfessionalScheduleModalNew;

