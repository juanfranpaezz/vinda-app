import React, { useState, useEffect } from 'react';
import * as professionalManagementAPI from '../../services/api/professionalManagementAPI';
import { getProfessionalRatingSummary } from '../../services/api/ratingAPI';
import { api } from '../../services/httpClient';
import logger from '../../utils/logger';
import LoadingSpinner, { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
// [UX-LOCK] ServiceScheduleMatrix removed Q4=B 2026-05-26 — único access point = sala (RoomScheduleModal).
// No re-agregar sin CEO OK. La configuración de slots dinámicos se hace desde DashboardBranches > sala > "Agregar Horarios".
import { Mail, Smartphone, BarChart3, Users, CheckCircle, Star, Building2 } from 'lucide-react';
import './Modal.css';
import './ProfessionalProfileModal.css';

/**
 * Modal para ver el perfil completo de un profesional.
 *
 * Muestra:
 * - Información personal (nombre, email, teléfono)
 * - Bio/descripción
 * - Otras empresas donde trabaja
 * - Configuración de permisos de horarios
 * - Horarios disponibles en la empresa actual
 * - Estadísticas reales (clientes atendidos, turnos completados, valoración)
 */
/**
 * @param {Function} [onEditAvailability] — opcional. Si se pasa, el bloque "Sin horarios" muestra
 *   un CTA "Configurar horarios" que cierra este modal y abre el de disponibilidad.
 *   Firma: onEditAvailability(professionalId, professionalName).
 *   R-46: prop opcional para no romper usos existentes que no lo pasan.
 */
const ProfessionalProfileModal = ({ isOpen, onClose, professionalId, companyId, onEditAvailability }) => {
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [profile, setProfile] = useState(null);
  const [stats, setStats] = useState(null);
  const [statsLoading, setStatsLoading] = useState(false);
  // [UX-LOCK] dynamicSlotsConfig state removed Q4=B 2026-05-26.
  // Slots dinámicos se configuran desde la sala (RoomScheduleModal), no desde el perfil del profesional.

  useEffect(() => {
    if (isOpen && professionalId && companyId) {
      loadProfile();
      loadStats();
    }
  }, [isOpen, professionalId, companyId]);

  const loadProfile = async () => {
    setLoading(true);
    setError(null);

    try {
      const data = await professionalManagementAPI.getProfessionalDetails(professionalId, companyId);
      setProfile(data);
    } catch (err) {
      logger.error('Error loading profile', err);
      setError('Error al cargar el perfil del profesional');
    } finally {
      setLoading(false);
    }
  };

  const loadStats = async () => {
    setStatsLoading(true);
    try {
      const [performanceList, ratingSummary] = await Promise.allSettled([
        api.get(`/owner/companies/${companyId}/stats/professional-performance`, {
          params: { period: 'LAST_3_MONTHS' },
        }),
        getProfessionalRatingSummary(professionalId),
      ]);

      const perf = performanceList.status === 'fulfilled'
        ? (Array.isArray(performanceList.value) ? performanceList.value : [])
            .find((p) => p.professionalId === professionalId || p.professionalId === Number(professionalId))
        : null;

      const rating = ratingSummary.status === 'fulfilled' ? ratingSummary.value : null;

      setStats({
        completedCount: perf?.completedCount ?? null,
        uniqueClients: null, // not available in current DTO
        avgRating: perf?.avgRating ?? rating?.average ?? null,
        totalRatings: rating?.totalCount ?? null,
      });
    } catch (err) {
      logger.error('Error loading stats', err);
      setStats(null);
    } finally {
      setStatsLoading(false);
    }
  };

  const getDayName = (weekday) => {
    const days = ['', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'];
    return days[weekday] || '';
  };

  const formatSchedule = (scheduleBlocks) => {
    const grouped = {};
    scheduleBlocks.forEach(block => {
      if (!grouped[block.weekday]) {
        grouped[block.weekday] = [];
      }
      grouped[block.weekday].push(block);
    });

    return Object.entries(grouped).map(([day, blocks]) => (
      <div key={day} className="schedule-day-row">
        <span className="schedule-day">{getDayName(parseInt(day))}:</span>
        <span className="schedule-times">
          {blocks.map((block, idx) => (
            <span key={idx} className="schedule-time-block">
              {block.startTime} - {block.endTime}
            </span>
          ))}
        </span>
      </div>
    ));
  };

  if (!isOpen) return null;

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content professional-profile-modal" onClick={(e) => e.stopPropagation()}>
        {/* Header */}
        <div className="modal-header">
          <h2 className="modal-title">Perfil del Profesional</h2>
          <button className="modal-close-btn" onClick={onClose}>
            ×
          </button>
        </div>

        {/* Body */}
        <div className="modal-body">
          {loading ? (
            <div className="modal-loading">
              <LoadingSpinnerBlock size="md" minHeight="140px" />
            </div>
          ) : error ? (
            <div className="modal-error">
              <p>{error}</p>
              <button className="btn btn-secondary" onClick={onClose}>
                Cerrar
              </button>
            </div>
          ) : profile ? (
            <>
              {/* Avatar y datos básicos */}
              <div className="profile-header">
                <div className="profile-avatar">
                  {profile.avatarUrl ? (
                    <img src={profile.avatarUrl} alt={profile.fullName} />
                  ) : (
                    <div className="avatar-placeholder">
                      {profile.fullName.charAt(0).toUpperCase()}
                    </div>
                  )}
                </div>
                <div className="profile-basic-info">
                  <h3 className="profile-name">{profile.fullName}</h3>
                  <div className="profile-contact">
                    <div className="contact-item">
                      <span className="contact-icon"><Mail className="vinda-icon" size={14} /></span>
                      <span className="contact-value">{profile.email}</span>
                    </div>
                    {profile.phone && (
                      <div className="contact-item">
                        <span className="contact-icon"><Smartphone className="vinda-icon" size={14} /></span>
                        <span className="contact-value">{profile.phone}</span>
                      </div>
                    )}
                  </div>
                </div>
              </div>

              {/* Bio */}
              {profile.bio && (
                <div className="profile-section">
                  <h4 className="section-title">Descripción</h4>
                  <p className="profile-bio">{profile.bio}</p>
                </div>
              )}

              {/* Horarios disponibles */}
              <div className="profile-section">
                <h4 className="section-title">Horarios Disponibles Actuales</h4>
                {profile.currentScheduleOverview?.availableScheduleBlocks?.length > 0 ? (
                  <div className="schedule-overview">
                    {formatSchedule(profile.currentScheduleOverview.availableScheduleBlocks)}
                  </div>
                ) : onEditAvailability ? (
                  /* CTA accionable cuando el dueño puede configurar — mejor UX que texto pasivo.
                     R-46: "Sin horarios" solo cuando no hay callback; con callback = dueño tiene poder de acción. */
                  <div className="no-schedule-cta">
                    <p className="no-schedule-cta__text">Este profesional todavía no tiene horarios configurados.</p>
                    <button
                      className="no-schedule-cta__btn"
                      onClick={() => {
                        onClose();
                        onEditAvailability(professionalId, profile.fullName);
                      }}
                    >
                      Configurar horarios
                    </button>
                  </div>
                ) : (
                  <p className="no-schedule">Sin horarios configurados</p>
                )}
              </div>

              {/* [UX-LOCK] ServiceScheduleMatrix render removed Q4=B 2026-05-26.
                  Único access point para configurar slots dinámicos = sala (DashboardBranches > Gestión de Horarios).
                  No re-agregar aquí sin CEO OK. */}

              {/* Estadísticas */}
              <div className="profile-section">
                <h4 className="section-title">Estadísticas</h4>
                {statsLoading ? (
                  <div style={{ display: 'flex', justifyContent: 'center', padding: '0.75rem 0' }}>
                    <LoadingSpinner size="sm" />
                  </div>
                ) : (
                  <div className="stats-preview">
                    <div className="stat-box">
                      <span className="stat-icon"><Users className="vinda-icon" size={16} /></span>
                      <div className="stat-info">
                        <span className="stat-label">Completados (3M)</span>
                        <span className="stat-value">
                          {stats?.completedCount != null
                            ? stats.completedCount
                            : <span className="stat-no-data">Sin datos</span>}
                        </span>
                      </div>
                    </div>
                    <div className="stat-box">
                      <span className="stat-icon"><CheckCircle className="vinda-icon" size={16} /></span>
                      <div className="stat-info">
                        <span className="stat-label">Total calificaciones</span>
                        <span className="stat-value">
                          {stats?.totalRatings != null
                            ? stats.totalRatings
                            : <span className="stat-no-data">Sin datos</span>}
                        </span>
                      </div>
                    </div>
                    <div className="stat-box">
                      <span className="stat-icon"><Star className="vinda-icon" size={16} /></span>
                      <div className="stat-info">
                        <span className="stat-label">Valoración promedio</span>
                        <span className="stat-value">
                          {stats?.avgRating != null
                            ? stats.avgRating.toFixed(1)
                            : <span className="stat-no-data">Sin datos</span>}
                        </span>
                      </div>
                    </div>
                  </div>
                )}
              </div>

              {/* Otras empresas */}
              {profile.companies && profile.companies.length > 0 && (
                <div className="profile-section">
                  <h4 className="section-title">Otras Empresas</h4>
                  <div className="companies-list">
                    {profile.companies.map((company) => (
                      <div key={company.id} className="company-chip">
                        <Building2 className="vinda-icon" size={14} /> {company.name}
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </>
          ) : null}
        </div>

        {/* Footer */}
        {!loading && !error && (
          <div className="modal-footer">
            <button className="btn btn-secondary" onClick={onClose}>
              Cerrar
            </button>
          </div>
        )}
      </div>
    </div>
  );
};

export default ProfessionalProfileModal;

