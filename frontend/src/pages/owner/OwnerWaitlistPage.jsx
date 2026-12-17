import React, { useState, useEffect, useCallback } from 'react';
import { useAuth } from '../../state/AuthContext';
import { ownerEmergencyAPI } from '../../services/api/ownerEmergencyAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './OwnerWaitlistPage.css';

/**
 * Panel del dueño: listas de espera activas de la empresa (Fase 6E).
 */
const OwnerWaitlistPage = () => {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId;

  const [list, setList] = useState([]);
  const [loading, setLoading] = useState(false);
  const [filterServiceId, setFilterServiceId] = useState('');
  const [filterProfessionalId, setFilterProfessionalId] = useState('');

  const fetchWaitlist = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    try {
      const data = await ownerEmergencyAPI.getWaitlist(companyId);
      setList(Array.isArray(data) ? data : []);
    } catch (err) {
      logger.error('[OwnerWaitlist] Error cargando listas de espera', err);
      showToast('Error al cargar listas de espera', 'error');
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => {
    fetchWaitlist();
  }, [fetchWaitlist]);

  if (!companyId) {
    return (
      <div className="owl-page owl-page--no-company">
        <p>No hay empresa seleccionada.</p>
      </div>
    );
  }

  const OFFER_TIMEOUT_HOURS = 24;
  const isOfferActive = (w) => {
    if (!w.notifiedAt) return false;
    const expires = new Date(w.notifiedAt).getTime() + OFFER_TIMEOUT_HOURS * 60 * 60 * 1000;
    return Date.now() < expires;
  };

  const filteredList = list.filter((w) => {
    if (filterServiceId && String(w.serviceId) !== String(filterServiceId)) return false;
    if (filterProfessionalId) {
      if (filterProfessionalId === 'any') {
        if (w.professionalId != null) return false;
      } else if (String(w.professionalId) !== String(filterProfessionalId)) return false;
    }
    return true;
  });

  const byService = filteredList.reduce((acc, w) => {
    const key = w.serviceId ?? 0;
    if (!acc[key]) acc[key] = { serviceName: w.serviceName || 'Sin servicio', items: [] };
    acc[key].items.push(w);
    return acc;
  }, {});

  const groups = Object.entries(byService).map(([id, g]) => ({ id: Number(id), ...g }));

  const uniqueServices = [...new Map(list.map((w) => [w.serviceId, { id: w.serviceId, name: w.serviceName || 'Sin servicio' }])).values()];
  const uniqueProfessionals = [
    { id: 'any', name: 'Cualquiera' },
    ...[...new Map(list.filter((w) => w.professionalId).map((w) => [w.professionalId, { id: w.professionalId, name: w.professionalName }])).values()],
  ];

  return (
    <div className="owl-page">
      <div className="owl-header">
        <h1 className="owl-title">Listas de espera</h1>
        <p className="owl-subtitle">
          Personas anotadas por servicio. Se les ofrece turno en orden cuando se libere uno.
        </p>
        {list.length > 0 && (
          <div className="owl-filter-bar">
            <label className="owl-filter-label">
              Servicio:
              <select
                value={filterServiceId}
                onChange={(e) => setFilterServiceId(e.target.value)}
                className="owl-filter-select"
              >
                <option value="">Todos</option>
                {uniqueServices.map((s) => (
                  <option key={s.id} value={s.id}>{s.name}</option>
                ))}
              </select>
            </label>
            <label className="owl-filter-label">
              Profesional:
              <select
                value={filterProfessionalId}
                onChange={(e) => setFilterProfessionalId(e.target.value)}
                className="owl-filter-select"
              >
                <option value="">Todos</option>
                {uniqueProfessionals.map((p) => (
                  <option key={p.id} value={p.id}>{p.name}</option>
                ))}
              </select>
            </label>
          </div>
        )}
      </div>

      {loading ? (
        <div className="owl-loading"><LoadingSpinnerBlock minHeight="200px" /></div>
      ) : list.length === 0 ? (
        <div className="owl-empty">
          <p>No hay nadie en lista de espera en este momento.</p>
        </div>
      ) : filteredList.length === 0 ? (
        <div className="owl-empty">
          <p>Ninguna entrada coincide con los filtros.</p>
        </div>
      ) : (
        <div className="owl-groups">
          {groups.map((group) => (
            <div key={group.id} className="owl-group">
              <h2 className="owl-group__title">{group.serviceName}</h2>
              <div className="owl-table-wrap">
                <table className="owl-table">
                  <thead>
                    <tr>
                      <th>#</th>
                      <th>Cliente</th>
                      <th>Profesional</th>
                      <th>Estado</th>
                      <th>Anotado</th>
                    </tr>
                  </thead>
                  <tbody>
                    {group.items.map((w, idx) => (
                      <tr key={w.id}>
                        <td>{idx + 1}</td>
                        <td>{w.userFullName || '—'}</td>
                        <td>{w.professionalName || 'Cualquiera'}</td>
                        <td>
                          {isOfferActive(w) ? (
                            <span className="owl-badge--offer">
                              En oferta
                            </span>
                          ) : (
                            <span className="owl-badge--waiting">
                              En espera
                            </span>
                          )}
                        </td>
                        <td>
                          {w.createdAt
                            ? new Date(w.createdAt).toLocaleString('es-AR', {
                                day: '2-digit',
                                month: '2-digit',
                                hour: '2-digit',
                                minute: '2-digit',
                              })
                            : '—'}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

export default OwnerWaitlistPage;
