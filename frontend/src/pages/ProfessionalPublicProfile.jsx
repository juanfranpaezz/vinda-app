import React, { useState, useEffect, useCallback } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { publicProfessionalsAPI } from '../services/api/publicProfessionalsAPI';
import Card from '../components/ui/Card';
import Button from '../components/ui/Button';
import LoadingSpinner from '../components/ui/LoadingSpinner';
import RatingSummaryDisplay from '../components/rating/RatingSummaryDisplay';
import { getProfessionalRatingSummary } from '../services/api/ratingAPI';
import { showToast } from '../utils/showToast';
import { getWeekdayName } from '../utils/dateUtils';
import logger from '../utils/logger';
import './ProfessionalPublicProfile.css';

const ProfessionalPublicProfile = () => {
  const { id } = useParams();
  const navigate = useNavigate();
  const [professional, setProfessional] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    if (id) {
      loadProfessional();
    } else {
      setError('ID de profesional no válido');
      setLoading(false);
    }
  }, [id]);

  const fetchProfessionalRatings = useCallback(() => getProfessionalRatingSummary(id), [id]);

  const loadProfessional = async () => {
    try {
      setLoading(true);
      setError('');
      const data = await publicProfessionalsAPI.getById(id);
      setProfessional(data);
    } catch (err) {
      const errorMessage = err.message || 'Error al cargar el perfil del profesional. Por favor, intenta nuevamente.';
      setError(errorMessage);
      showToast('Error al cargar perfil', 'error');
      logger.error('Error loading professional', err);
    } finally {
      setLoading(false);
    }
  };

  const handleRequestAppointment = () => {
    if (professional?.companyId) {
      navigate(`/reservar/${professional.companyId}`, { state: { preferredProfessionalId: parseInt(id) } });
    } else {
      navigate('/companies');
      showToast('Este profesional aún no está asociado a una empresa', 'info');
    }
  };

  const formatTime = (time) => {
    if (!time) return '';
    let timeStr = time;
    if (typeof time === 'string' && time.includes(':')) {
      const [hours, minutes] = time.split(':');
      const hour = parseInt(hours, 10);
      const ampm = hour >= 12 ? 'PM' : 'AM';
      const displayHour = hour % 12 || 12;
      return `${displayHour}:${minutes} ${ampm}`;
    }
    return timeStr;
  };

  if (loading) {
    return (
      <div className="ppp-container">
        <div className="ppp-loading">
          <LoadingSpinner />
        </div>
      </div>
    );
  }

  if (error || !professional) {
    return (
      <div className="ppp-container">
        {error && (
          <div className="ppp-error-box">
            <span></span>
            <span>{error}</span>
          </div>
        )}
        {!professional && !error && (
          <div className="ppp-error-box">
            <span></span>
            <span>No se pudo cargar la información del profesional</span>
          </div>
        )}
        <Button variant="secondary" onClick={() => navigate('/professionals')}>
          ← Volver a Profesionales
        </Button>
      </div>
    );
  }

  // Agrupar horarios por día de la semana
  const scheduleByDay = {};
  if (professional.schedule && professional.schedule.length > 0) {
    professional.schedule
      .filter((s) => s.isActive)
      .forEach((schedule) => {
        const dayName = getWeekdayName(schedule.weekday);
        if (!scheduleByDay[dayName]) {
          scheduleByDay[dayName] = [];
        }
        scheduleByDay[dayName].push(schedule);
      });
  }

  const hasSchedule = Object.keys(scheduleByDay).length > 0;

  return (
    <div className="ppp-container">
      <Button
        variant="secondary"
        onClick={() => navigate('/professionals')}
        className="ppp-back-btn"
        style={{ marginBottom: '2rem' }}
      >
        ← Volver a Profesionales
      </Button>

      <Card>
        <h1 className="ppp-title">{professional.fullName || 'Profesional'}</h1>

        {professional.bio && (
          <div>
            <h2 className="ppp-section-title">Sobre el Profesional</h2>
            <p className="ppp-bio">{professional.bio}</p>
          </div>
        )}

        {hasSchedule && (
          <div className="ppp-section">
            <h2 className="ppp-section-title">Horarios Disponibles</h2>
            <div className="ppp-schedule-grid">
              {Object.entries(scheduleByDay)
                .sort(([dayA], [dayB]) => {
                  const order = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'];
                  return order.indexOf(dayA) - order.indexOf(dayB);
                })
                .map(([dayName, schedules]) => (
                  <div key={dayName} className="ppp-schedule-item">
                    <div className="ppp-day-name">{dayName}</div>
                    {schedules.map((schedule, idx) => (
                      <div key={idx} className="ppp-time">
                        {formatTime(schedule.startTime)} - {formatTime(schedule.endTime)}
                      </div>
                    ))}
                  </div>
                ))}
            </div>
          </div>
        )}

        {!hasSchedule && (
          <div className="ppp-section">
            <h2 className="ppp-section-title">Horarios Disponibles</h2>
            <div className="ppp-empty-schedule">
              Este profesional aún no ha configurado sus horarios disponibles.
            </div>
          </div>
        )}

        {/* Sección de calificaciones */}
        <div className="ppp-ratings-section">
          <RatingSummaryDisplay
            fetchSummary={fetchProfessionalRatings}
            dimension="professionalAverage"
            title="Calificaciones del profesional"
          />
        </div>

        <div className="ppp-btn-container">
          <Button
            variant="primary"
            onClick={handleRequestAppointment}
            className="ppp-cta-btn"
          >
            Ver Horarios Disponibles
          </Button>
        </div>
      </Card>
    </div>
  );
};

export default ProfessionalPublicProfile;
