import React, { useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { UserCircle, User } from 'lucide-react';
import { useAuth } from '../state/AuthContext';
import { useProfessional } from '../state/ProfessionalContext';
import { useClient } from '../state/ClientContext';
import { authAPI } from '../services/api/authAPI';
import Card from '../components/ui/Card';
import Button from '../components/ui/Button';
import LoadingSpinner from '../components/ui/LoadingSpinner';
import logger from '../utils/logger';
import './Dashboard.css';
import { formatDate, formatTime } from '../utils/dateUtils';
import { loadAllAppointmentsCoordinated } from '../utils/appointmentLoaders';
import { getAppointmentStatusLabel } from '../utils/statusLabels';

/**
 * Dashboard unificado para usuarios con ambos roles (profesional y cliente).
 * Muestra resumen de turnos como profesional y como cliente.
 * 
 * Aplica Single Responsibility Principle - solo muestra el resumen del dashboard.
 */
const Dashboard = () => {
  const { isProfessional, isClient, isOwner, user } = useAuth();
  const navigate = useNavigate();
  
  const {
    appointments: professionalAppointments,
    loadAppointments: loadProfessionalAppointments,
    profile: professionalProfile,
  } = useProfessional();
  
  const {
    appointments: ClientAppointments,
    loadAppointments: loadClientAppointments,
    getUpcomingAppointments,
  } = useClient();

  /**
   * Helper para cargar appointments coordinadamente.
   *  FIX: Evita race conditions usando función helper reutilizable.
   */
  const loadAppointmentsCoordinated = React.useCallback(async () => {
    await loadAllAppointmentsCoordinated(
      loadProfessionalAppointments,
      loadClientAppointments,
      { showToastOnError: false, logErrors: true } // No mostrar toast en dashboard, solo log
    );
  }, [loadProfessionalAppointments, loadClientAppointments]);

  // Verificar roles del usuario mediante endpoints del backend
  useEffect(() => {
    // Verificar si es owner
    authAPI.checkOwnerSetup()
      .then((ownerSetupCheck) => {
        if (ownerSetupCheck && ownerSetupCheck.hasCompany) {
          // Es owner y tiene empresa, puede ver el dashboard
          if (isProfessional) {
            loadAppointmentsCoordinated();
          }
        } else if (ownerSetupCheck && !ownerSetupCheck.hasCompany && isOwner) {
          // ONBOARD-01: Owner sin empresa → wizard de creación de empresa (CEO 2026-05-06 refactor).
          // Wizard movido de /registro-negocio (public, eliminada) a /owner/create-business (protected).
          navigate('/owner/create-business', { replace: true });
        } else {
          // Verificar si es profesional
          authAPI.checkProfessionalSetup()
            .then((professionalSetupCheck) => {
              if (professionalSetupCheck && professionalSetupCheck.hasCompany) {
                // Es profesional y tiene empresa, puede ver el dashboard
                loadAppointmentsCoordinated();
              } else {
                // No es owner ni profesional, o no tiene empresa, redirigir
                navigate('/client/appointments', { replace: true });
              }
            })
            .catch((error) => {
              logger.error('Error verificando setup de profesional', error);
              // Si falla, redirigir a appointments
              navigate('/client/appointments', { replace: true });
            });
        }
      })
      .catch((error) => {
        logger.error('Error verificando setup de owner', error);
        // Si falla, verificar si es profesional
        authAPI.checkProfessionalSetup()
          .then((professionalSetupCheck) => {
            if (professionalSetupCheck && professionalSetupCheck.hasCompany) {
              loadAppointmentsCoordinated();
            } else {
              navigate('/client/appointments', { replace: true });
            }
          })
          .catch((err) => {
            logger.error('Error verificando setup de profesional', err);
            navigate('/client/appointments', { replace: true });
          });
      });
  }, [navigate, isProfessional, isOwner, loadAppointmentsCoordinated]);

  const upcomingProfessionalAppointments = Array.isArray(professionalAppointments)
    ? professionalAppointments
        .filter(apt => new Date(apt.startAt) > new Date() && apt.status !== 'CANCELLED')
        .slice(0, 5)
    : [];

  const upcomingClientAppointments = Array.isArray(ClientAppointments)
    ? ClientAppointments
        .filter(apt => new Date(apt.startAt) > new Date() && apt.status !== 'CANCELLED')
        .sort((a, b) => new Date(a.startAt) - new Date(b.startAt))
        .slice(0, 5)
    : [];

  return (
    <div className="dash-container">
      <h1 className="dash-title">Panel de control</h1>

      <div className="dash-grid">
        {/* Vista Profesional */}
        <Card>
          <div className="dash-card-header">
            <h2 className="dash-section-title"><UserCircle className="vinda-icon" size={18} /> Como Profesional</h2>
            <Button variant="secondary" onClick={() => navigate('/professional/schedule')} className="dash-btn-sm">
              Ver Agenda Completa
            </Button>
          </div>

          {upcomingProfessionalAppointments.length === 0 ? (
            <div className="dash-empty">
              <p>No tenés turnos programados como profesional</p>
              <Button variant="primary" onClick={() => navigate('/professional/schedule')} className="dash-btn-sm--mt">
                Gestionar Agenda
              </Button>
            </div>
          ) : (
            <div>
              {upcomingProfessionalAppointments.map((apt) => (
                <div key={apt.id} className="dash-apt-item">
                  <div className="dash-apt-name">{apt.ClientName || 'Sin cliente'}</div>
                  <div className="dash-apt-date">{formatDate(apt.startAt)} - {formatTime(apt.startAt)}</div>
                  <div className="dash-apt-status">Estado: {getAppointmentStatusLabel(apt.status)}</div>
                </div>
              ))}
            </div>
          )}
        </Card>

        {/* Vista Cliente */}
        <Card>
          <div className="dash-card-header">
            <h2 className="dash-section-title"><User className="vinda-icon" size={18} /> Como Cliente</h2>
            <Button variant="secondary" onClick={() => navigate('/client/appointments')} className="dash-btn-sm">
              Ver Mis Turnos
            </Button>
          </div>

          {upcomingClientAppointments.length === 0 ? (
            <div className="dash-empty">
              <p>No tenés turnos programados como cliente</p>
              <Button variant="primary" onClick={() => navigate('/professionals')} className="dash-btn-sm--mt">
                Buscar Profesionales
              </Button>
            </div>
          ) : (
            <div>
              {upcomingClientAppointments.map((apt) => (
                <div key={apt.id} className="dash-apt-item">
                  <div className="dash-apt-name">{apt.professionalName || 'Reserva de espacio'}</div>
                  <div className="dash-apt-date">{formatDate(apt.startAt)} - {formatTime(apt.startAt)}</div>
                  <div className="dash-apt-status">Estado: {getAppointmentStatusLabel(apt.status)}</div>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>

      {/* Acciones rápidas */}
      <Card className="dash-card-mt">
        <h2 className="dash-section-title">Acciones Rápidas</h2>
        <div className="dash-quick-actions">
          <Button variant="primary" onClick={() => navigate('/professional/schedule')}>Gestionar Agenda</Button>
          <Button variant="primary" onClick={() => navigate('/professional/clients')}>Ver Clientes</Button>
          <Button variant="primary" onClick={() => navigate('/professionals')}>Buscar Profesionales</Button>
          <Button variant="secondary" onClick={() => navigate('/client/appointments')}>Mis Turnos</Button>
        </div>
      </Card>
    </div>
  );
};

export default Dashboard;

