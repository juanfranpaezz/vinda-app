import React, { useState, useEffect, useCallback } from 'react';
import { Bell, CheckCircle, Mail, Smartphone } from 'lucide-react';
import { useAuth } from '../../state/AuthContext';
import { reminderSentAPI } from '../../services/api/reminderSentAPI';
import Card from '../../components/ui/Card';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './RemindersSentPage.css';

/**
 * Dashboard de visibilidad de recordatorios automáticos enviados.
 *
 * El owner VE qué recordatorios se enviaron — no tiene que hacer nada.
 * Solo lectura. Filtrable por fecha.
 */
const RemindersSentPage = () => {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId;

  const todayISO = new Date().toISOString().slice(0, 10);
  const [selectedDate, setSelectedDate] = useState(todayISO);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  const load = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    setError(null);
    try {
      const res = await reminderSentAPI.getRemindersSent(companyId, selectedDate);
      setData(res);
    } catch (err) {
      setError('No se pudieron cargar los recordatorios. Intentá de nuevo.');
      logger.error('[RemindersSentPage] Error cargando recordatorios', err);
    } finally {
      setLoading(false);
    }
  }, [companyId, selectedDate]);

  useEffect(() => {
    load();
  }, [load]);

  const formatDate = (isoStr) => {
    try {
      return new Date(isoStr).toLocaleString('es-AR', {
        hour: '2-digit',
        minute: '2-digit',
      });
    } catch {
      return isoStr;
    }
  };

  const isToday = selectedDate === todayISO;

  return (
    <div className="reminders-sent-page">
      {/* Encabezado */}
      <div className="reminders-sent-page__header">
        <div className="reminders-sent-page__title-row">
          <Bell size={22} color="var(--color-accent)" />
          <h1 className="reminders-sent-page__title">
            Recordatorios enviados
          </h1>
          {data !== null && (
            <span className="reminders-sent-page__badge">
              {data.totalSent}
            </span>
          )}
        </div>
        <p className="reminders-sent-page__subtitle">
          Los recordatorios se envían automáticamente — no necesitás hacer nada.
          Acá podés ver el historial de lo que se mandó.
        </p>
      </div>

      {/* Filtro de fecha */}
      <div className="reminders-sent-page__filter">
        <label className="reminders-sent-page__filter-label">
          Fecha:
        </label>
        <input
          type="date"
          value={selectedDate}
          onChange={(e) => setSelectedDate(e.target.value)}
          max={todayISO}
          className="reminders-sent-page__date-input"
        />
        {!isToday && (
          <button
            onClick={() => setSelectedDate(todayISO)}
            className="reminders-sent-page__today-btn"
          >
            Hoy
          </button>
        )}
      </div>

      {/* Contenido */}
      {loading ? (
        <LoadingSpinnerBlock minHeight="200px" />
      ) : error ? (
        <Card>
          <p className="reminders-sent-page__error">
            {error}
          </p>
        </Card>
      ) : !data || data.totalSent === 0 ? (
        <Card>
          <div className="reminders-sent-page__empty">
            <Bell size={32} className="reminders-sent-page__empty-icon" />
            <p className="reminders-sent-page__empty-text">
              {isToday
                ? 'No se enviaron recordatorios hoy todavía.'
                : `No se enviaron recordatorios el ${new Date(selectedDate + 'T12:00:00').toLocaleDateString('es-AR')}.`}
            </p>
            <p className="reminders-sent-page__empty-hint">
              Los recordatorios se envían automáticamente 24h antes del turno.
            </p>
          </div>
        </Card>
      ) : (
        <div className="reminders-sent-page__list">
          {data.items.map((item) => (
            <Card key={item.id} className="reminders-sent-page__item">
              <div className="reminders-sent-page__item-content">
                {/* Info del turno */}
                <div className="reminders-sent-page__item-info">
                  <div className="reminders-sent-page__item-client-row">
                    <CheckCircle size={15} color="var(--color-success)" />
                    <span className="reminders-sent-page__item-client">
                      {item.clientName || 'Cliente sin nombre'}
                    </span>
                  </div>
                  <div className="reminders-sent-page__item-details">
                    {item.serviceName && (
                      <span>{item.serviceName}</span>
                    )}
                    {item.appointmentDate && item.appointmentTime && (
                      <span className="reminders-sent-page__item-detail-muted">
                        Turno: {item.appointmentDate} a las {item.appointmentTime}
                      </span>
                    )}
                    {item.branchName && (
                      <span className="reminders-sent-page__item-detail-muted">· {item.branchName}</span>
                    )}
                  </div>
                </div>

                {/* Canal y hora de envío */}
                <div className="reminders-sent-page__item-meta">
                  <div className="reminders-sent-page__item-channels">
                    <span title="Email enviado" className="reminders-sent-page__channel">
                      <Mail size={13} /> Email
                    </span>
                    <span title="Push enviada" className="reminders-sent-page__channel">
                      <Smartphone size={13} /> Push
                    </span>
                  </div>
                  <span className="reminders-sent-page__item-time">
                    Enviado a las {formatDate(item.sentAt)}
                    {item.hoursBefore != null && ` (${item.hoursBefore}h antes)`}
                  </span>
                </div>
              </div>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
};

export default RemindersSentPage;
