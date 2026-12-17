import React, { useEffect, useState } from 'react';
import { getMySchedule } from '../../services/api/employeeScheduleAPI';
import { useAuth } from '../../state/AuthContext';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import './MyWeekSchedule.css';

const WEEKDAY_ORDER = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
const WEEKDAY_LABELS = {
  MONDAY: 'Lunes', TUESDAY: 'Martes', WEDNESDAY: 'Miércoles',
  THURSDAY: 'Jueves', FRIDAY: 'Viernes', SATURDAY: 'Sábado', SUNDAY: 'Domingo',
};

const MyWeekSchedule = () => {
  const { currentCompany } = useAuth();
  const [schedules, setSchedules] = useState([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (!currentCompany?.id) return;
    setLoading(true);
    getMySchedule(currentCompany.id)
      .then(setSchedules)
      .catch(() => showToast('Error cargando horarios', 'error'))
      .finally(() => setLoading(false));
  }, [currentCompany?.id]);

  // Aplanar todos los bloques y agrupar por día
  const blocksByDay = {};
  WEEKDAY_ORDER.forEach(d => { blocksByDay[d] = []; });
  schedules.forEach(s => {
    (s.blocks || []).forEach(b => {
      if (b.weekday && blocksByDay[b.weekday]) {
        blocksByDay[b.weekday].push({
          ...b,
          setName: s.name,
          validFrom: s.validFrom,
          validUntil: s.validUntil,
        });
      }
    });
  });

  const hasAnyBlock = Object.values(blocksByDay).some(arr => arr.length > 0);

  return (
    <div className="mws-page">
      <h1 className="mws-title">Mi semana</h1>
      <p className="mws-subtitle">Tu grilla de horarios de trabajo asignada por la empresa.</p>

      {loading ? (
        <LoadingSpinnerBlock minHeight="200px" />
      ) : !hasAnyBlock ? (
        <div className="mws-empty">
          <div className="mws-empty__icon"></div>
          <div className="mws-empty__title">Sin horarios asignados</div>
          <div className="mws-empty__sub">Tu empresa todavía no te asignó horarios de trabajo. Contactá a tu encargado.</div>
        </div>
      ) : (
        <div className="mws-list">
          {WEEKDAY_ORDER.map(day => {
            const blocks = blocksByDay[day];
            if (blocks.length === 0) return null;
            blocks.sort((a, b) => (a.startTime || '').localeCompare(b.startTime || ''));
            return (
              <div key={day} className="mws-day-card">
                <div className="mws-day-name">{WEEKDAY_LABELS[day]}</div>
                {blocks.map((b, i) => (
                  <div
                    key={i}
                    className="mws-block"
                    style={{ borderTop: i > 0 ? '1px solid var(--color-surface-raised)' : 'none' }}
                  >
                    <span className="mws-block-time">{formatTime(b.startTime)} – {formatTime(b.endTime)}</span>
                    <span className="mws-block-set">{b.setName}</span>
                  </div>
                ))}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};

function formatTime(t) {
  if (!t) return '';
  if (typeof t === 'string') {
    const parts = t.split(':');
    return `${parts[0]}:${parts[1]}`;
  }
  return t;
}

export default MyWeekSchedule;
