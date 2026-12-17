import React, { useState, useEffect, useCallback } from 'react';
import { useAuth } from '../../state/AuthContext';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import Input from '../../components/ui/Input';
import Modal from '../../components/ui/Modal';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import {
  getStrikePolicy,
  getClientsWithStrikes,
  getClientsAtLimit,
  searchClientsWithStrikes,
  getClientStrikeDetail,
  resetClientStrikes,
  annulStrikeEvent
} from '../../services/api/strikeAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './DashboardClients.css';

const STRIKE_TYPE_LABELS = {
  LATE_CANCELLATION: 'Cancelación tardía',
  NO_SHOW: 'No asistió',
  MAX_CHANGES_EXCEEDED: 'Exceso de cambios',
};

const DashboardClients = () => {
  const { currentCompany } = useAuth();
  const [clients, setClients] = useState([]);
  const [policy, setPolicy] = useState(null);
  const [loading, setLoading] = useState(true);
  const [searchTerm, setSearchTerm] = useState('');
  const [filterAtLimit, setFilterAtLimit] = useState(false);

  const [selectedClient, setSelectedClient] = useState(null);
  const [clientDetail, setClientDetail] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [showDetailModal, setShowDetailModal] = useState(false);

  const [annulReason, setAnnulReason] = useState('');
  const [annulEventId, setAnnulEventId] = useState(null);

  const loadData = useCallback(async () => {
    try {
      setLoading(true);
      const [policyRes, clientsRes] = await Promise.all([
        getStrikePolicy(),
        filterAtLimit ? getClientsAtLimit() : getClientsWithStrikes()
      ]);
      setPolicy(policyRes);
      setClients(clientsRes);
    } catch (error) {
      logger.error('Error loading data', error);
      showToast('Error al cargar datos', 'error');
    } finally {
      setLoading(false);
    }
  }, [filterAtLimit]);

  useEffect(() => { loadData(); }, [loadData]);

  const handleSearch = async (term) => {
    setSearchTerm(term);
    if (!term.trim()) { loadData(); return; }
    try {
      const data = await searchClientsWithStrikes(term);
      setClients(data);
    } catch (error) {
      logger.error('Error searching clients', error);
    }
  };

  const handleFilterToggle = (checked) => {
    setFilterAtLimit(checked);
  };

  const openDetail = async (client) => {
    setSelectedClient(client);
    setShowDetailModal(true);
    setDetailLoading(true);
    try {
      const detail = await getClientStrikeDetail(client.clientId);
      setClientDetail(detail);
    } catch (error) {
      logger.error('Error loading client detail', error);
      showToast('Error al cargar detalle del cliente', 'error');
    } finally {
      setDetailLoading(false);
    }
  };

  const closeDetail = () => {
    setShowDetailModal(false);
    setSelectedClient(null);
    setClientDetail(null);
    setAnnulEventId(null);
    setAnnulReason('');
  };

  const handleResetAll = async (clientId, clientName) => {
    if (!await showConfirm(
      `¿Estás seguro de eliminar TODAS las penalizaciones de ${clientName}? Esta acción no se puede deshacer.`,
      { title: 'Resetear todas las penalizaciones', confirmText: 'Resetear todas', danger: true }
    )) return;

    try {
      await resetClientStrikes(clientId);
      showToast(`Se eliminaron todas las penalizaciones de ${clientName}`, 'success');
      closeDetail();
      loadData();
    } catch (error) {
      showToast('Error al resetear penalizaciones', 'error');
    }
  };

  const handleAnnulEvent = async () => {
    if (!annulEventId) return;
    try {
      await annulStrikeEvent(annulEventId, annulReason || 'Anulado por el dueño');
      showToast('Penalización anulada correctamente', 'success');
      setAnnulEventId(null);
      setAnnulReason('');
      const detail = await getClientStrikeDetail(selectedClient.clientId);
      setClientDetail(detail);
      loadData();
    } catch (error) {
      showToast(error?.response?.data?.message || 'Error al anular strike', 'error');
    }
  };

  const getStrikeLevel = (count, max) => {
    if (count >= max) return 'critical';
    if (count >= max - 1) return 'warning';
    if (count > 0) return 'low';
    return 'ok';
  };

  const formatDate = (dateString) => {
    if (!dateString) return '—';
    return new Date(dateString).toLocaleDateString('es-AR', {
      day: '2-digit', month: '2-digit', year: 'numeric',
      hour: '2-digit', minute: '2-digit'
    });
  };

  const maxStrikes = policy?.maxStrikes || 3;

  return (
    <div className="dc-container">
      <div className="dc-header">
        <div>
          <h1 className="dc-title">Mis Clientes</h1>
          {currentCompany && (
            <p className="dc-subtitle">{currentCompany.companyName}</p>
          )}
        </div>
      </div>

      {/* Resumen */}
      {policy && (
        <div className="dc-summary-row">
          <div className="dc-summary-card">
            <span className="dc-summary-number">{clients.length}</span>
            <span className="dc-summary-label">Clientes con penalizaciones</span>
          </div>
          <div className="dc-summary-card">
            <span className="dc-summary-number">{clients.filter(c => c.strikeCount >= maxStrikes).length}</span>
            <span className="dc-summary-label">En límite</span>
          </div>
          <div className="dc-summary-card">
            <span className="dc-summary-number">{clients.reduce((sum, c) => sum + (c.noShowCount || 0), 0)}</span>
            <span className="dc-summary-label">Inasistencias totales</span>
          </div>
          <div className="dc-summary-card">
            <span className="dc-summary-number">{maxStrikes}</span>
            <span className="dc-summary-label">Penalizaciones máx. configuradas</span>
          </div>
        </div>
      )}

      {/* Filtros */}
      <div className="dc-filters">
        <Input
          type="text"
          placeholder="Buscar cliente por nombre..."
          value={searchTerm}
          onChange={(e) => handleSearch(e.target.value)}
          className="dc-search-wrap"
        />
        <label className="dc-filter-check">
          <input
            type="checkbox"
            checked={filterAtLimit}
            onChange={(e) => handleFilterToggle(e.target.checked)}
          />
          <span>Solo en límite</span>
        </label>
      </div>

      {/* Lista de clientes */}
      {loading ? (
        <div className="dc-loading"><LoadingSpinnerBlock minHeight="220px" /></div>
      ) : clients.length === 0 ? (
        <Card>
          <div className="dc-empty">
            <p className="dc-empty-title">
              {searchTerm ? 'No se encontraron resultados' : 'No hay clientes con penalizaciones'}
            </p>
            <p className="dc-empty-text">
              {searchTerm 
                ? 'Probá con otro nombre' 
                : 'Cuando un cliente reciba una penalización, aparecerá acá.'}
            </p>
          </div>
        </Card>
      ) : (
        <div className="dc-grid">
          {clients.map(client => {
            const level = getStrikeLevel(client.strikeCount, maxStrikes);
            return (
              <Card key={client.clientId} hover onClick={() => openDetail(client)}
                    className={`dc-client-card dc-level-${level}`}>
                <div className="dc-card-header">
                  <div className="dc-card-avatar">
                    {(client.clientName || '?').charAt(0).toUpperCase()}
                  </div>
                  <div className="dc-card-info">
                    <h3 className="dc-card-name">{client.clientName}</h3>
                    <p className="dc-card-email">{client.clientEmail}</p>
                  </div>
                  <div className={`dc-badge dc-badge-${level}`}>
                    {client.strikeCount}/{maxStrikes}
                  </div>
                </div>

                <div className="dc-card-bar">
                  <div className="dc-card-bar-fill"
                       style={{ width: `${Math.min((client.strikeCount / maxStrikes) * 100, 100)}%` }} />
                </div>

                <div className="dc-card-stats">
                  {client.noShowCount > 0 && (
                    <span className="dc-card-stat">
                      {client.noShowCount} inasistencia{client.noShowCount !== 1 ? 's' : ''}
                    </span>
                  )}
                  {client.lastStrikeAt && (
                    <span className="dc-card-stat dc-card-stat-date">
                      Último: {formatDate(client.lastStrikeAt)}
                    </span>
                  )}
                </div>

                {client.lastStrikeReason && (
                  <p className="dc-card-reason">{client.lastStrikeReason}</p>
                )}
              </Card>
            );
          })}
        </div>
      )}

      {/* Modal de detalle */}
      <Modal isOpen={showDetailModal} onClose={closeDetail}
             title={selectedClient ? `Penalizaciones de ${selectedClient.clientName}` : 'Detalle'}>
        {detailLoading ? (
          <div className="dc-loading"><LoadingSpinnerBlock size="md" minHeight="160px" /></div>
        ) : clientDetail ? (
          <div className="dc-detail">
            {/* Cabecera del detalle */}
            <div className="dc-detail-summary">
              <div className="dc-detail-counter">
                <span className="dc-detail-big">{clientDetail.strikeCount}</span>
                <span className="dc-detail-small">/ {maxStrikes} penalizaciones</span>
              </div>
              {clientDetail.noShowCount > 0 && (
                <div className="dc-detail-noshow">
                  {clientDetail.noShowCount} inasistencia{clientDetail.noShowCount !== 1 ? 's' : ''}
                </div>
              )}
            </div>

            {/* Historial de eventos */}
            <div className="dc-detail-section">
              <h4 className="dc-detail-section-title">Historial de penalizaciones</h4>

              {(!clientDetail.events || clientDetail.events.length === 0) ? (
                <p className="dc-detail-empty">
                  No hay eventos registrados. Las penalizaciones anteriores al sistema de historial solo muestran el total acumulado.
                </p>
              ) : (
                <div className="dc-events-list">
                  {clientDetail.events.map(event => (
                    <div key={event.id} className={`dc-event ${!event.active ? 'dc-event-annulled' : ''}`}>
                      <div className="dc-event-header">
                        <span className={`dc-event-type dc-event-type-${event.type}`}>
                          {STRIKE_TYPE_LABELS[event.type] || event.type}
                        </span>
                        <span className="dc-event-date">{formatDate(event.createdAt)}</span>
                      </div>
                      <p className="dc-event-reason">{event.reason}</p>

                      {!event.active && (
                        <div className="dc-event-annul-info">
                          Anulado {event.annulledAt ? `el ${formatDate(event.annulledAt)}` : ''}
                          {event.annulledReason && ` — ${event.annulledReason}`}
                        </div>
                      )}

                      {event.active && annulEventId !== event.id && (
                        <button className="dc-event-annul-btn"
                                onClick={(e) => { e.stopPropagation(); setAnnulEventId(event.id); }}>
                          Anular esta penalización
                        </button>
                      )}

                      {annulEventId === event.id && (
                        <div className="dc-annul-form">
                          <Input
                            type="text"
                            placeholder="Motivo de la anulación (opcional)"
                            value={annulReason}
                            onChange={(e) => setAnnulReason(e.target.value)}
                          />
                          <div className="dc-annul-actions">
                            <Button variant="secondary" size="small"
                                    onClick={() => { setAnnulEventId(null); setAnnulReason(''); }}>
                              Cancelar
                            </Button>
                            <Button variant="primary" size="small" onClick={handleAnnulEvent}>
                              Confirmar anulación
                            </Button>
                          </div>
                        </div>
                      )}
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* Notas del sistema */}
            {clientDetail.notes && (
              <div className="dc-detail-section">
                <h4 className="dc-detail-section-title">Notas</h4>
                <pre className="dc-detail-notes">{clientDetail.notes}</pre>
              </div>
            )}

            {/* Acciones */}
            {clientDetail.strikeCount > 0 && (
              <div className="dc-detail-actions">
                <Button variant="secondary"
                        onClick={() => handleResetAll(clientDetail.clientId, clientDetail.clientName)}>
                  Resetear todas las penalizaciones
                </Button>
              </div>
            )}
          </div>
        ) : null}
      </Modal>
    </div>
  );
};

export default DashboardClients;
