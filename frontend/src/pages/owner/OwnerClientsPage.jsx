import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Users, Search, AlertTriangle, ChevronRight, ArrowUpDown } from 'lucide-react';
import { useAuth } from '../../state/AuthContext';
import Card from '../../components/ui/Card';
import Input from '../../components/ui/Input';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { ownerClientsAPI } from '../../services/api/ownerClientsAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './OwnerClientsPage.css';

/** Returns true if client hasn't visited in 30+ days */
const isAtRisk = (lastVisitDate) => {
  if (!lastVisitDate) return true; // never visited = at risk
  const diffMs = Date.now() - new Date(lastVisitDate).getTime();
  const diffDays = diffMs / (1000 * 60 * 60 * 24);
  return diffDays >= 30;
};

/**
 * OwnerClientsPage — "Mis Clientes"
 * Shows a real list of clients who have booked at the company,
 * with basic CRM stats: total appointments, last visit date.
 * Fixes BRK-002: previously this route showed strikes, not actual clients.
 */
const OwnerClientsPage = () => {
  const { currentCompany } = useAuth();
  const navigate = useNavigate();
  const [clients, setClients] = useState([]);
  const [loading, setLoading] = useState(true);
  const [searchTerm, setSearchTerm] = useState('');
  // QW-4: sort options
  const [sortBy, setSortBy] = useState('name'); // 'name' | 'lastVisit' | 'atRisk'

  const loadClients = useCallback(async () => {
    if (!currentCompany?.companyId) return;
    try {
      setLoading(true);
      const data = await ownerClientsAPI.getClients(currentCompany.companyId);
      setClients(data || []);
    } catch (error) {
      logger.error('Error loading clients', error);
      showToast('Error al cargar los clientes', 'error');
    } finally {
      setLoading(false);
    }
  }, [currentCompany?.companyId]);

  useEffect(() => {
    loadClients();
  }, [loadClients]);

  const filteredClients = useMemo(() => {
    let result = clients.filter((c) => {
      if (!searchTerm.trim()) return true;
      const term = searchTerm.toLowerCase();
      return (
        (c.fullName || '').toLowerCase().includes(term) ||
        (c.email || '').toLowerCase().includes(term) ||
        (c.phone || '').toLowerCase().includes(term)
      );
    });

    // QW-4: sort
    if (sortBy === 'lastVisit') {
      // Oldest first (at-risk clients on top)
      result = [...result].sort((a, b) => {
        if (!a.lastVisitDate && !b.lastVisitDate) return 0;
        if (!a.lastVisitDate) return -1;
        if (!b.lastVisitDate) return 1;
        return new Date(a.lastVisitDate) - new Date(b.lastVisitDate);
      });
    } else if (sortBy === 'atRisk') {
      result = [...result].filter((c) => isAtRisk(c.lastVisitDate));
    } else {
      // Default: alphabetical
      result = [...result].sort((a, b) =>
        (a.fullName || '').localeCompare(b.fullName || '', 'es')
      );
    }
    return result;
  }, [clients, searchTerm, sortBy]);

  const formatDate = (dateString) => {
    if (!dateString) return '—';
    return new Date(dateString).toLocaleDateString('es-AR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
    });
  };

  return (
    <div className="owner-clients-page">
      <div className="owner-clients-page__header">
        <div>
          <h1 className="owner-clients-page__title">
            <Users size={26} className="owner-clients-page__title-icon" />
            Mis Clientes
          </h1>
          {currentCompany?.companyName && (
            <p className="owner-clients-page__company-name">
              {currentCompany.companyName}
            </p>
          )}
        </div>
        <Link to="/dashboard/strikes" className="owner-clients-page__strikes-link">
          Ver penalizaciones
        </Link>
      </div>

      {/* Search + Sort controls */}
      <div className="owner-clients-page__controls">
        <div className="owner-clients-page__search">
          <Input
            type="text"
            placeholder="Buscar por nombre, email o teléfono..."
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
          />
        </div>
        {/* QW-4: Sort options */}
        <div className="owner-clients-page__sort">
          <ArrowUpDown size={14} className="owner-clients-page__sort-icon" />
          {[
            { value: 'name', label: 'Nombre' },
            { value: 'lastVisit', label: 'Última visita' },
            { value: 'atRisk', label: 'En riesgo' },
          ].map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setSortBy(opt.value)}
              className={`owner-clients-page__sort-btn ${sortBy === opt.value ? 'owner-clients-page__sort-btn--active' : ''}`}
            >
              {opt.label}
            </button>
          ))}
        </div>
      </div>

      {loading ? (
        <LoadingSpinnerBlock minHeight="220px" />
      ) : filteredClients.length === 0 ? (
        <Card>
          <div className="owner-clients-page__empty">
            {searchTerm ? (
              <>
                <p className="owner-clients-page__empty-title">No se encontraron resultados</p>
                <p className="owner-clients-page__empty-text">
                  Probá con otro nombre, email o teléfono.
                </p>
              </>
            ) : (
              <>
                <Users size={40} className="owner-clients-page__empty-icon" />
                <p className="owner-clients-page__empty-title">Todavía no tenés clientes registrados</p>
                <p className="owner-clients-page__empty-text">
                  Cuando un cliente reserve un turno en tu negocio, aparecerá acá con su historial de visitas.
                </p>
              </>
            )}
          </div>
        </Card>
      ) : (
        <>
          <p className="owner-clients-page__count">
            {filteredClients.length} cliente{filteredClients.length !== 1 ? 's' : ''}
            {searchTerm ? ` encontrado${filteredClients.length !== 1 ? 's' : ''}` : ' en tu negocio'}
          </p>
          <div className="owner-clients-page__grid">
            {filteredClients.map((client) => (
              <Card
                key={client.clientId}
                className="owner-clients-page__card"
                onClick={() => navigate(`/dashboard/clients/${client.clientId}`)}
              >
                <div className="owner-clients-page__card-top">
                  <div className="owner-clients-page__avatar">
                    {(client.fullName || '?').charAt(0).toUpperCase()}
                    {/* QW-4: "En riesgo" dot */}
                    {isAtRisk(client.lastVisitDate) && (
                      <span className="owner-clients-page__risk-dot" title="Sin visita en 30+ días" />
                    )}
                  </div>
                  <div className="owner-clients-page__card-info">
                    <div className="owner-clients-page__name-row">
                      <span className="owner-clients-page__client-name">
                        {client.fullName || 'Sin nombre'}
                      </span>
                      {/* QW-4: "En riesgo" badge */}
                      {isAtRisk(client.lastVisitDate) && (
                        <span className="owner-clients-page__risk-badge">
                          En riesgo
                        </span>
                      )}
                    </div>
                    <div className="owner-clients-page__client-email">
                      {client.email || '—'}
                    </div>
                  </div>
                  <ChevronRight size={16} className="owner-clients-page__chevron" />
                </div>

                <div className="owner-clients-page__stats">
                  <div className="owner-clients-page__stat">
                    <div className="owner-clients-page__stat-label">Turnos totales</div>
                    <div className="owner-clients-page__stat-value">
                      {client.totalAppointments}
                    </div>
                  </div>
                  <div className="owner-clients-page__stat">
                    <div className="owner-clients-page__stat-label">Última visita</div>
                    <div className="owner-clients-page__stat-value--date">
                      {formatDate(client.lastVisitDate)}
                    </div>
                  </div>
                </div>

                {client.phone && (
                  <div className="owner-clients-page__phone">
                    Tel: {client.phone}
                  </div>
                )}
              </Card>
            ))}
          </div>
        </>
      )}
    </div>
  );
};

export default OwnerClientsPage;
