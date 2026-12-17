import React, { useState, useEffect } from 'react';
import { getOwnerProfessionalAppointments } from '../../services/api/appointmentAPI';
import { Card } from '../ui/Card';
import { Button } from '../ui/Button';
import AppointmentDetailModal from './AppointmentDetailModal';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import '../professional/ProfessionalAppointmentsView.css'; // Reuse styles

/**
 * Componente para que Owner/Supervisor vea los appointments de un profesional en su empresa.
 * 
 * Uso típico:
 * - Owner abre el perfil de un profesional desde el listado de profesionales de la empresa
 * - Muestra solo los turnos de ese profesional EN ESA EMPRESA
 * 
 * @param {Object} props
 * @param {number} props.companyId - ID de la empresa del owner
 * @param {string} props.companyName - Nombre de la empresa
 * @param {number} props.professionalId - ID del profesional
 * @param {string} props.professionalName - Nombre del profesional
 */
export const OwnerViewProfessionalAppointments = ({
  companyId,
  companyName,
  professionalId,
  professionalName,
}) => {
  const [appointments, setAppointments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [filter, setFilter] = useState('all'); // 'all', 'AVAILABLE', 'CONFIRMED'
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [totalElements, setTotalElements] = useState(0);
  const [selectedAppointment, setSelectedAppointment] = useState(null);
  const [showDetailModal, setShowDetailModal] = useState(false);

  useEffect(() => {
    loadAppointments();
  }, [companyId, professionalId, filter, page]);

  const loadAppointments = async () => {
    try {
      setLoading(true);
      
      // Calcular rango de fechas (próximos 30 días)
      const startDate = new Date().toISOString().split('T')[0];
      const endDate = new Date(Date.now() + 30 * 24 * 60 * 60 * 1000)
        .toISOString()
        .split('T')[0];

      const params = {
        startDate,
        endDate,
        page,
        size: 20,
      };

      // Agregar filtro de status
      if (filter !== 'all') {
        params.status = filter;
      }

      //  Llamar al endpoint de owner (filtra automáticamente por empresa)
      const response = await getOwnerProfessionalAppointments(
        companyId,
        professionalId,
        params
      );
      
      setAppointments(response.content);
      setTotalPages(response.totalPages);
      setTotalElements(response.totalElements);
    } catch (error) {
      logger.error('Error loading professional appointments', error);
      
      if (error.response?.status === 404) {
        showToast('El profesional no está asignado a esta empresa', 'error');
      } else if (error.response?.status === 403) {
        showToast('No tenés permisos para ver los turnos de este profesional', 'error');
      } else {
        showToast('Error al cargar turnos del profesional', 'error');
      }
    } finally {
      setLoading(false);
    }
  };

  const formatDate = (dateStr) => {
    return new Date(dateStr).toLocaleDateString('es-AR', {
      weekday: 'short',
      day: 'numeric',
      month: 'short',
    });
  };

  const formatTime = (timeStr) => {
    return timeStr.substring(0, 5); // "HH:mm:ss" -> "HH:mm"
  };

  const handleAppointmentClick = (apt) => {
    setSelectedAppointment({
      ...apt,
      start: apt.startTime,
      end: apt.endTime,
      service: apt.serviceName,
      roomNumber: apt.roomName,
    });
    setShowDetailModal(true);
  };

  const getStatusBadge = (status) => {
    const badges = {
      AVAILABLE: { label: 'Disponible', className: 'badge-available' },
      CONFIRMED: { label: 'Confirmado', className: 'badge-confirmed' },
      PENDING: { label: 'Pendiente', className: 'badge-pending' },
      PENDING_APPROVAL: { label: 'Aprobación', className: 'badge-approval' },
      IN_PROGRESS: { label: 'En curso', className: 'badge-progress' },
      COMPLETED: { label: 'Completado', className: 'badge-completed' },
      CANCELLED: { label: 'Cancelado', className: 'badge-cancelled' },
    };
    return badges[status] || { label: status, className: '' };
  };

  if (loading && appointments.length === 0) {
    return (
      <div className="loading">
        <LoadingSpinnerBlock minHeight="200px" />
      </div>
    );
  }

  return (
    <>
    <div className="professional-appointments-view">
      <Card>
        <div className="appointments-header">
          <div>
            <h2>Turnos de {professionalName}</h2>
            <p className="subtitle">{companyName}</p>
          </div>

          {/* Filtros */}
          <div className="filter-buttons">
            <Button
              variant={filter === 'all' ? 'primary' : 'outline'}
              onClick={() => setFilter('all')}
            >
              Todos
            </Button>
            <Button
              variant={filter === 'AVAILABLE' ? 'primary' : 'outline'}
              onClick={() => setFilter('AVAILABLE')}
            >
              Disponibles
            </Button>
            <Button
              variant={filter === 'CONFIRMED' ? 'primary' : 'outline'}
              onClick={() => setFilter('CONFIRMED')}
            >
              Confirmados
            </Button>
          </div>
        </div>

        {/* Stats */}
        {totalElements > 0 && (
          <div className="appointments-stats">
            <span>Total: {totalElements} turnos</span>
          </div>
        )}

        {appointments.length === 0 ? (
          <div className="no-appointments">
            {filter === 'all' 
              ? 'Este profesional no tiene turnos programados'
              : `No hay turnos ${filter === 'AVAILABLE' ? 'disponibles' : 'confirmados'}`
            }
          </div>
        ) : (
          <>
            <div className="appointments-list">
              {appointments.map((apt) => (
                <div
                  key={apt.id}
                  className="appointment-item"
                  onClick={() => handleAppointmentClick(apt)}
                  style={{ cursor: 'pointer' }}
                  role="button"
                  tabIndex={0}
                  onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && handleAppointmentClick(apt)}
                >
                  <div className="appointment-date">
                    {formatDate(apt.date)}
                  </div>
                  <div className="appointment-time">
                    {formatTime(apt.startTime)} - {formatTime(apt.endTime)}
                  </div>
                  <div className="appointment-location">
                    {/*  Mostrar sala y sucursal */}
                    <span className="branch">{apt.branchName}</span>
                    {' - '}
                    <span className="room">{apt.roomName}</span>
                  </div>
                  <div className="appointment-client">
                    {apt.clientNames && apt.clientNames.length > 0
                      ? apt.clientNames.join(', ')
                      : 'Sin cliente asignado'
                    }
                  </div>
                  {apt.serviceName && (
                    <div className="appointment-service">
                      {apt.serviceName} ({apt.serviceDuration} min)
                    </div>
                  )}
                  <div className="appointment-capacity">
                    {apt.currentParticipants || 0} / {apt.maxCapacity || 1}
                  </div>
                  <div className={`appointment-status ${getStatusBadge(apt.status).className}`}>
                    {getStatusBadge(apt.status).label}
                  </div>
                </div>
              ))}
            </div>

            {/* Paginación */}
            {totalPages > 1 && (
              <div className="pagination">
                <Button
                  disabled={page === 0}
                  onClick={() => setPage(page - 1)}
                >
                  Anterior
                </Button>
                <span>
                  Página {page + 1} de {totalPages}
                </span>
                <Button
                  disabled={page >= totalPages - 1}
                  onClick={() => setPage(page + 1)}
                >
                  Siguiente
                </Button>
              </div>
            )}
          </>
        )}
      </Card>
    </div>

      {/* Modal de detalles — owner ve datos de clientes */}
      {showDetailModal && selectedAppointment && (
        <AppointmentDetailModal
          appointment={selectedAppointment}
          viewerRole="owner"
          onClose={() => {
            setShowDetailModal(false);
            setSelectedAppointment(null);
          }}
          onEdit={null}
          onCancel={null}
        />
      )}
    </>
  );
};

