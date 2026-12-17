import React, { useEffect, useState, useCallback } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { CalendarRange } from 'lucide-react';
import { useFriendsContext } from '../../state/FriendsContext';
import { showToast } from '../../utils/showToast';
import { createCoordinationSession, listCoordinationSessions } from '../../services/api/coordinationAPI';
import ParticipantPicker from '../../components/client/coordination/ParticipantPicker';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './CoordinationPages.css';

const CoordinationListPage = () => {
  const navigate = useNavigate();
  const { friends, loading: friendsLoading, refreshFriends } = useFriendsContext();
  const [sessions, setSessions] = useState([]);
  const [loading, setLoading] = useState(true);
  const [filter, setFilter] = useState('');
  const [modal, setModal] = useState(false);
  const [selectedIds, setSelectedIds] = useState([]);
  const [start, setStart] = useState('');
  const [end, setEnd] = useState('');
  const [title, setTitle] = useState('');
  const [saving, setSaving] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await listCoordinationSessions(filter || undefined);
      setSessions(Array.isArray(data) ? data : []);
    } catch (e) {
      logger.error('Error al cargar sesiones de coordinación', e);
      showToast(e.message || 'Error al cargar sesiones', 'error');
      setSessions([]);
    } finally {
      setLoading(false);
    }
  }, [filter]);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    refreshFriends();
  }, [refreshFriends]);

  const openModal = () => {
    const t = new Date();
    const iso = t.toISOString().slice(0, 10);
    setStart(iso);
    setEnd(iso);
    setSelectedIds([]);
    setTitle('');
    setModal(true);
  };

  const submitCreate = async (e) => {
    e.preventDefault();
    if (!selectedIds.length) {
      showToast('Elegí al menos un amigo', 'error');
      return;
    }
    if (!start || !end) {
      showToast('Indicá el rango de fechas', 'error');
      return;
    }
    setSaving(true);
    try {
      const created = await createCoordinationSession({
        friendUserIds: selectedIds,
        dateRangeStart: start,
        dateRangeEnd: end,
        title: title.trim() || undefined,
      });
      showToast('Sesión creada', 'success');
      setModal(false);
      if (created?.id) {
        navigate(`/client/coordination/${created.id}`);
      } else {
        load();
      }
    } catch (err) {
      showToast(err.message || 'No se pudo crear', 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="coord-page">
      <header className="coord-header">
        <div>
          <h1 className="coord-title">
            <CalendarRange size={28} aria-hidden /> Coordinar horarios
          </h1>
          <p className="coord-sub">Buscar hueco con amigos (max. 8 personas).</p>
        </div>
        <button type="button" className="coord-btn coord-btn--primary" onClick={openModal}>
          Nueva sesión
        </button>
      </header>

      <div className="coord-filters">
        <label>
          Estado:{' '}
          <select value={filter} onChange={(e) => setFilter(e.target.value)}>
            <option value="">Todos</option>
            <option value="OPEN">Abiertas</option>
            <option value="RESOLVED">Resueltas</option>
            <option value="CANCELLED">Canceladas</option>
            <option value="EXPIRED">Expiradas</option>
          </select>
        </label>
      </div>

      {loading ? (
        <LoadingSpinnerBlock />
      ) : sessions.length === 0 ? (
        <p className="coord-empty">No hay sesiones. Creá una para invitar amigos.</p>
      ) : (
        <ul className="coord-session-list">
          {sessions.map((s) => (
            <li key={s.id} className="coord-session-row">
              <Link to={`/client/coordination/${s.id}`} className="coord-session-link">
                <strong>{s.title || 'Sin título'}</strong>
                <span className="coord-session-meta">
                  {s.dateRangeStart} → {s.dateRangeEnd} · {getCoordinationStatusLabel(s.status)}
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}

      {modal && (
        <div className="coord-modal-backdrop" role="presentation" onClick={() => !saving && setModal(false)}>
          <div
            className="coord-modal"
            role="dialog"
            aria-labelledby="coord-modal-title"
            onClick={(ev) => ev.stopPropagation()}
          >
            <h2 id="coord-modal-title">Nueva coordinación</h2>
            <form onSubmit={submitCreate}>
              <label className="coord-field">
                Titulo (opcional)
                <input value={title} onChange={(e) => setTitle(e.target.value)} maxLength={200} />
              </label>
              <div className="coord-field-row">
                <label>
                  Desde
                  <input type="date" value={start} onChange={(e) => setStart(e.target.value)} required />
                </label>
                <label>
                  Hasta
                  <input type="date" value={end} onChange={(e) => setEnd(e.target.value)} required />
                </label>
              </div>
              <fieldset className="coord-field">
                <legend>Amigos a invitar</legend>
                {friendsLoading ? (
                  <LoadingSpinnerBlock />
                ) : (
                  <ParticipantPicker friends={friends} selectedIds={selectedIds} onChange={setSelectedIds} disabled={saving} />
                )}
              </fieldset>
              <div className="coord-modal-actions">
                <button type="button" className="coord-btn coord-btn--ghost" disabled={saving} onClick={() => setModal(false)}>
                  Cancelar
                </button>
                <button type="submit" className="coord-btn coord-btn--primary" disabled={saving}>
                  Crear
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default CoordinationListPage;
