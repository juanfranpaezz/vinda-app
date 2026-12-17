import React, { useState, useEffect, useMemo } from 'react';
import { useParams } from 'react-router-dom';
import { scheduleRequestsAPI } from '../../utils/scheduleManagementAPI';
import AdvancedCalendar from '../../components/calendar/AdvancedCalendar';
import { format, addDays, startOfWeek, parseISO } from 'date-fns';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './ScheduleRequestsPage.css';

/**
 * Convierte changeData a formato de appointments y schedule para el calendario.
 * Soporta dos formatos:
 * 1. Batch generation (Map con roomId, daysOfWeek, etc.)
 * 2. Standard (List<ScheduleBlockDTO>)
 */
const convertChangeDataToCalendarFormat = (changeData, validFrom, validUntil) => {
  if (!changeData) return { appointments: [], schedule: {} };

  // Detectar formato batch (Map con roomId)
  const isBatchFormat = changeData.roomId || changeData.daysOfWeek;
  
  if (isBatchFormat) {
    // Formato batch: generar appointments desde la configuración
    const appointments = [];
    const schedule = {};
    
    const daysOfWeek = changeData.daysOfWeek || [];
    const startTime = changeData.startTime || '09:00';
    const endTime = changeData.endTime || '18:00';
    const slotDurationMinutes = changeData.slotDurationMinutes || 45;
    
    // Mapeo de días de semana (MONDAY=1, TUESDAY=2, etc.)
    const weekdayMap = {
      'MONDAY': 1, 'TUESDAY': 2, 'WEDNESDAY': 3, 'THURSDAY': 4,
      'FRIDAY': 5, 'SATURDAY': 6, 'SUNDAY': 7
    };
    
    // Crear schedule (horarios recurrentes)
    daysOfWeek.forEach(dayStr => {
      const weekdayNum = weekdayMap[dayStr] || 1;
      schedule[weekdayNum] = {
        start: startTime,
        end: endTime
      };
    });
    
    // Generar appointments para el rango de fechas
    if (validFrom && validUntil) {
      const startDate = parseISO(validFrom);
      const endDate = parseISO(validUntil);
      let currentDate = new Date(startDate);
      
      while (currentDate <= endDate) {
        const weekdayNum = currentDate.getDay() === 0 ? 7 : currentDate.getDay();
        const weekdayStr = Object.keys(weekdayMap).find(k => weekdayMap[k] === weekdayNum);
        
        if (daysOfWeek.includes(weekdayStr)) {
          // Generar slots para este día
          const [startHour, startMin] = startTime.split(':').map(Number);
          const [endHour, endMin] = endTime.split(':').map(Number);
          
          let currentSlot = new Date(currentDate);
          currentSlot.setHours(startHour, startMin, 0, 0);
          
          const endSlot = new Date(currentDate);
          endSlot.setHours(endHour, endMin, 0, 0);
          
          while (currentSlot < endSlot) {
            const slotEnd = new Date(currentSlot);
            slotEnd.setMinutes(slotEnd.getMinutes() + slotDurationMinutes);
            
            if (slotEnd <= endSlot) {
              appointments.push({
                id: `slot-${format(currentSlot, 'yyyy-MM-dd-HH-mm')}`,
                date: format(currentSlot, 'yyyy-MM-dd'),
                start: format(currentSlot, 'HH:mm'),
                end: format(slotEnd, 'HH:mm'),
                client: 'Disponible',
                service: 'Horario propuesto',
                status: 'Pendiente aprobación',
                companyName: changeData.roomName || 'Sala',
                roomNumber: changeData.roomId?.toString() || '',
              });
            }
            
            currentSlot = slotEnd;
          }
        }
        
        currentDate = addDays(currentDate, 1);
      }
    }
    
    return { appointments, schedule };
  } else if (Array.isArray(changeData)) {
    // Formato estándar: List<ScheduleBlockDTO>
    const appointments = [];
    const schedule = {};
    
    changeData.forEach(block => {
      const weekdayNum = block.weekday || 1;
      schedule[weekdayNum] = {
        start: block.startTime || '09:00',
        end: block.endTime || '18:00'
      };
      
      // Si hay validFrom/validUntil, generar appointments
      if (validFrom && validUntil) {
        const startDate = parseISO(validFrom);
        const endDate = parseISO(validUntil);
        let currentDate = new Date(startDate);
        
        while (currentDate <= endDate) {
          const currentWeekday = currentDate.getDay() === 0 ? 7 : currentDate.getDay();
          
          if (currentWeekday === weekdayNum) {
            const [startHour, startMin] = (block.startTime || '09:00').split(':').map(Number);
            const [endHour, endMin] = (block.endTime || '18:00').split(':').map(Number);
            
            const slotStart = new Date(currentDate);
            slotStart.setHours(startHour, startMin, 0, 0);
            
            const slotEnd = new Date(currentDate);
            slotEnd.setHours(endHour, endMin, 0, 0);
            
            appointments.push({
              id: `block-${weekdayNum}-${format(slotStart, 'yyyy-MM-dd')}`,
              date: format(slotStart, 'yyyy-MM-dd'),
              start: format(slotStart, 'HH:mm'),
              end: format(slotEnd, 'HH:mm'),
              client: 'Disponible',
              service: 'Horario propuesto',
              status: 'Pendiente aprobación',
              companyName: 'Sala',
            });
          }
          
          currentDate = addDays(currentDate, 1);
        }
      }
    });
    
    return { appointments, schedule };
  }
  
  return { appointments: [], schedule: {} };
};

/**
 * Página de solicitudes de cambios de horarios (Professional).
 * 
 * Muestra solicitudes pendientes y permite aprobar/rechazar.
 */
const ScheduleRequestsPage = () => {
  const { id } = useParams(); // ID específico si viene de notificación
  const [requests, setRequests] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [processingId, setProcessingId] = useState(null);
  const [responseMessages, setResponseMessages] = useState({});

  useEffect(() => {
    loadRequests();
  }, []);

  const loadRequests = async () => {
    setLoading(true);
    setError(null);
    
    try {
      const data = await scheduleRequestsAPI.getPendingRequests();
      setRequests(data || []);
    } catch (err) {
      logger.error('Error loading schedule requests', err);
      setError('Error al cargar las solicitudes. Por favor, intenta de nuevo.');
    } finally {
      setLoading(false);
    }
  };

  const handleApprove = async (requestId) => {
    if (processingId) return;
    
    const message = responseMessages[requestId] || '';
    setProcessingId(requestId);
    
    try {
      await scheduleRequestsAPI.approveRequest(requestId, message);
      showToast('Solicitud aprobada. Los horarios han sido actualizados.', 'success');
      await loadRequests();
    } catch (err) {
      logger.error('Error approving request', err);
      showToast('Error al aprobar la solicitud. Por favor, intenta de nuevo.', 'error');
    } finally {
      setProcessingId(null);
    }
  };

  const handleReject = async (requestId) => {
    if (processingId) return;
    
    const message = responseMessages[requestId] || '';
    
    if (!message.trim()) {
      showToast('Por favor, indica el motivo del rechazo.', 'warning');
      return;
    }
    
    if (!await showConfirm('¿Estás seguro de que quieres rechazar esta solicitud?', { title: 'Rechazar solicitud', confirmText: 'Rechazar', danger: true })) {
      return;
    }
    
    setProcessingId(requestId);
    
    try {
      await scheduleRequestsAPI.rejectRequest(requestId, message);
      showToast('Solicitud rechazada.', 'success');
      await loadRequests();
    } catch (err) {
      logger.error('Error rejecting request', err);
      showToast('Error al rechazar la solicitud. Por favor, intenta de nuevo.', 'error');
    } finally {
      setProcessingId(null);
    }
  };

  const parseChangeData = (changeDataJson) => {
    try {
      return JSON.parse(changeDataJson);
    } catch {
      return null;
    }
  };

  const formatWeekday = (weekday) => {
    const days = ['', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'];
    return days[weekday] || `Día ${weekday}`;
  };

  if (loading) {
    return (
      <div className="schedule-requests-page">
        <div className="requests-header">
          <h1>Solicitudes de Horarios</h1>
        </div>
        <div className="requests-content">
          <div className="requests-loading">
            <LoadingSpinnerBlock minHeight="240px" />
          </div>
        </div>
      </div>
    );
  }

  if (error) {
    return (
      <div className="schedule-requests-page">
        <div className="requests-header">
          <h1>Solicitudes de Horarios</h1>
        </div>
        <div className="requests-content">
          <div className="requests-error">
            <p>{error}</p>
            <button onClick={loadRequests} className="btn-retry">
              Reintentar
            </button>
          </div>
        </div>
      </div>
    );
  }

  if (requests.length === 0) {
    return (
      <div className="schedule-requests-page">
        <div className="requests-header">
          <h1>Solicitudes de Horarios</h1>
          <p>Gestiona las solicitudes de cambios de horarios de tus empresas</p>
        </div>
        <div className="requests-content">
          <div className="requests-empty">
            <p>No tenés solicitudes pendientes</p>
            <span>Cuando una empresa solicite cambiar tus horarios, van a aparecer acá.</span>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="schedule-requests-page">
      <div className="requests-header">
        <h1>Solicitudes de Horarios</h1>
        <p>Tenés {requests.length} solicitud(es) pendiente(s)</p>
      </div>
      
      <div className="requests-content">
        <div className="requests-list">
          {requests.map((request) => {
            // changeData puede venir como string JSON o ya parseado
            const changeData = typeof request.changeData === 'string' 
              ? parseChangeData(request.changeData) 
              : request.changeData;
            const isExpired = request.isExpired;
            const canRespond = request.canBeResponded;
            
            return (
              <div 
                key={request.id} 
                id={`request-${request.id}`}
                className={`request-card ${isExpired ? 'expired' : ''} ${id && parseInt(id) === request.id ? 'highlighted' : ''}`}
              >
                <div className="request-header">
                  <div className="request-company">
                    <h3>{request.companyName}</h3>
                    <span className="request-type">{request.requestType}</span>
                  </div>
                  <div className="request-date">
                    {new Date(request.createdAt).toLocaleDateString('es-AR', {
                      year: 'numeric',
                      month: 'long',
                      day: 'numeric'
                    })}
                  </div>
                </div>

                <div className="request-body">
                  <p className="request-requester">
                    Solicitado por: <strong>{request.requesterName || request.requesterEmail || 'Sistema'}</strong>
                  </p>
                  
                  {/* Calendario con horarios propuestos */}
                  {changeData && (
                    <RequestCalendar 
                      changeData={changeData}
                      validFrom={request.validFrom || request.createdAt}
                      validUntil={request.validUntil}
                      roomName={(typeof changeData === 'object' && changeData.roomName) || request.companyName}
                    />
                  )}

                  {/* Lista de cambios (formato estándar) */}
                  {changeData && Array.isArray(changeData) && (
                    <div className="request-changes">
                      <h4>Resumen de cambios:</h4>
                      <div className="changes-list">
                        {changeData.map((block, idx) => (
                          <div key={idx} className="change-item">
                            <span className="change-day">{formatWeekday(block.weekday)}</span>
                            <span className="change-time">
                              {block.startTime} - {block.endTime}
                            </span>
                          </div>
                        ))}
                      </div>
                    </div>
                  )}

                  {isExpired && (
                    <div className="request-expired-badge">
                       Esta solicitud ha expirado
                    </div>
                  )}
                </div>

                {canRespond && (
                  <div className="request-actions">
                    <div className="response-message-section">
                      <label>Mensaje (opcional para aprobar, obligatorio para rechazar):</label>
                      <textarea
                        value={responseMessages[request.id] || ''}
                        onChange={(e) => setResponseMessages({
                          ...responseMessages,
                          [request.id]: e.target.value
                        })}
                        placeholder="Ej: Perfecto, estoy de acuerdo con los cambios."
                        rows="2"
                        disabled={processingId === request.id}
                      />
                    </div>
                    <div className="request-buttons">
                      <button
                        className="btn-approve"
                        onClick={() => handleApprove(request.id)}
                        disabled={processingId === request.id}
                      >
                        {processingId === request.id ? 'Procesando...' : ' Aprobar'}
                      </button>
                      <button
                        className="btn-reject"
                        onClick={() => handleReject(request.id)}
                        disabled={processingId === request.id}
                      >
                        {processingId === request.id ? 'Procesando...' : ' Rechazar'}
                      </button>
                    </div>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
};

/**
 * Componente de calendario para mostrar horarios propuestos en una solicitud
 */
const RequestCalendar = ({ changeData, validFrom, validUntil, roomName }) => {
  const calendarData = useMemo(() => {
    return convertChangeDataToCalendarFormat(changeData, validFrom, validUntil);
  }, [changeData, validFrom, validUntil]);

  // Calcular fecha inicial para el calendario
  const initialDate = validFrom ? parseISO(validFrom) : new Date();
  
  // Calcular rango de fechas para mostrar
  const startDate = validFrom ? parseISO(validFrom) : new Date();
  const endDate = validUntil ? parseISO(validUntil) : addDays(new Date(), 30);

  return (
    <div className="request-calendar-container">
      <h4 className="request-calendar-title">
         Horarios propuestos en {roomName}
      </h4>
      <div className="request-calendar-wrapper">
        <AdvancedCalendar
          appointments={calendarData.appointments}
          schedule={calendarData.schedule}
          defaultView="week"
          canCreate={false}
          canEdit={false}
          canDelete={false}
          showToolbar={true}
          showModal={false}
          containerHeight="500px"
          initialDate={initialDate}
          slotDuration={changeData?.slotDurationMinutes || 45}
        />
      </div>
    </div>
  );
};

export default ScheduleRequestsPage;

