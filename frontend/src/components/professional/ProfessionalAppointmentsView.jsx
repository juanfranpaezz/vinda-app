import React, { useState, useEffect } from 'react';
import { getProfessionalAppointments } from '../../services/api/appointmentAPI';
import { Card } from '../ui/Card';
import { Button } from '../ui/Button';
import AppointmentDetailModal from '../owner/AppointmentDetailModal';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import logger from '../../utils/logger';
import './ProfessionalAppointmentsView.css';

/**
 * Componente para que el profesional vea sus appointments filtrados por empresa.
 * 
 * Uso:
 * - Desde el sub-header de una empresa: pasar currentCompanyId
 * - Desde vista general: no pasar companyId (muestra todas las empresas)
 * 
 * @param {Object} props
 * @param {number} props.companyId - ID de empresa para filtrar (opcional)
 * @param {string} props.companyName - Nombre de empresa para mostrar en título
 */
export const ProfessionalAppointmentsView = ({ companyId, companyName }) => {
  const [appointments, setAppointments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [filter, setFilter] = useState('all'); // 'all', 'AVAILABLE', 'CONFIRMED'
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [selectedAppointment, setSelectedAppointment] = useState(null);
  const [showDetailModal, setShowDetailModal] = useState(false);

  useEffect(() => {
    loadAppointments();
  }, [companyId, filter, page]);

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

      //  CLAVE: Agregar companyId si está presente (filtro multi-tenant)
      if (companyId) {
        params.companyId = companyId;
      }

      // Agregar filtro de status
      if (filter !== 'all') {
        params.status = filter;
      }

      const response = await getProfessionalAppointments(params);
      
      setAppointments(response.content);
      setTotalPages(response.totalPages);
    } catch (error) {
      logger.error('Error loading appointments', error);
      showToast('Error al cargar turnos', 'error');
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
          <h2>
            {companyId 
              ? `Turnos en ${companyName}` 
              : 'Todos mis turnos'
            }
          </h2>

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

        {appointments.length === 0 ? (
          <div className="no-appointments">
            No hay turnos para mostrar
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
                      : 'Sin cliente'
                    }
                  </div>
                  {apt.serviceName && (
                    <div className="appointment-service">
                      {apt.serviceName}
                    </div>
                  )}
                  <div className="appointment-capacity">
                    {apt.currentParticipants || 0} / {apt.maxCapacity || 1}
                  </div>
                  <div className={`appointment-status ${getStatusBadge(apt.status).className}`}>
                    {getStatusBadge(apt.status).label}
                  </div>
                  {apt.isWalkInBooking && (
                    <div className="appointment-status" style={{ background: '#fef3c7', color: '#92400e' }}>
                      Presencial
                    </div>
                  )}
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

      {/* Modal de detalles — profesional ve datos de clientes */}
      {showDetailModal && selectedAppointment && (
        <AppointmentDetailModal
          appointment={selectedAppointment}
          viewerRole="professional"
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

