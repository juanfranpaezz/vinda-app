import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useAuth } from '../../state/AuthContext';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { listClientBlocks, createClientBlock, deleteClientBlock } from '../../services/api/clientBlockAPI';
import { ownerClientsAPI } from '../../services/api/ownerClientsAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './ClientBlocksPage.css';

const ClientBlocksPage = () => {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId ?? currentCompany?.id;
  const [blocks, setBlocks] = useState([]);
  const [loading, setLoading] = useState(true);
  const [blockReason, setBlockReason] = useState('MANUAL');
  const [submitting, setSubmitting] = useState(false);

  // Client search state
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState([]);
  const [selectedClient, setSelectedClient] = useState(null);
  const [searching, setSearching] = useState(false);
  const [showDropdown, setShowDropdown] = useState(false);
  const searchDebounceRef = useRef(null);
  const dropdownRef = useRef(null);

  const loadBlocks = useCallback(async () => {
    if (!companyId) return;
    try {
      setLoading(true);
      const data = await listClientBlocks(companyId);
      setBlocks(Array.isArray(data) ? data : []);
    } catch (e) {
      logger.error('Error al cargar bloqueos', e);
      showToast('Error al cargar bloqueos', 'error');
      setBlocks([]);
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => { loadBlocks(); }, [loadBlocks]);

  // Close dropdown on outside click
  useEffect(() => {
    const handler = (e) => {
      if (dropdownRef.current && !dropdownRef.current.contains(e.target)) {
        setShowDropdown(false);
      }
    };
    document.addEventListener('mousedown', handler);
    return () => document.removeEventListener('mousedown', handler);
  }, []);

  const handleSearchChange = (e) => {
    const q = e.target.value;
    setSearchQuery(q);
    setSelectedClient(null);
    if (searchDebounceRef.current) clearTimeout(searchDebounceRef.current);
    if (!q.trim() || q.trim().length < 2) {
      setSearchResults([]);
      setShowDropdown(false);
      return;
    }
    searchDebounceRef.current = setTimeout(async () => {
      setSearching(true);
      try {
        const data = await ownerClientsAPI.getClients(companyId);
        const lower = q.toLowerCase();
        const filtered = (Array.isArray(data) ? data : []).filter(c =>
          (c.clientName || '').toLowerCase().includes(lower) ||
          (c.clientEmail || '').toLowerCase().includes(lower)
        ).slice(0, 8);
        setSearchResults(filtered);
        setShowDropdown(filtered.length > 0);
      } catch {
        setSearchResults([]);
        setShowDropdown(false);
      } finally {
        setSearching(false);
      }
    }, 300);
  };

  const handleSelectClient = (client) => {
    setSelectedClient(client);
    setSearchQuery(client.clientName || client.clientEmail || '');
    setShowDropdown(false);
    setSearchResults([]);
  };

  const handleBlock = async (e) => {
    e.preventDefault();
    if (!selectedClient) {
      showToast('Buscá y seleccioná un cliente de la lista', 'error');
      return;
    }
    const clientId = selectedClient.clientId || selectedClient.id;
    if (!await showConfirm(`¿Bloquear a ${selectedClient.clientName}? No podrá reservar turnos ni enviar mensajes hasta que lo desbloquees.`, { title: 'Bloquear cliente', danger: true })) return;
    try {
      setSubmitting(true);
      await createClientBlock(companyId, { clientId, reason: blockReason });
      showToast('Cliente bloqueado', 'success');
      setSearchQuery('');
      setSelectedClient(null);
      loadBlocks();
    } catch (err) {
      const msg = err?.response?.data?.message || err?.message || 'Error al bloquear';
      showToast(msg, 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const handleUnblock = async (block) => {
    if (!await showConfirm(`¿Desbloquear a ${block.clientName}?`, { title: 'Desbloquear' })) return;
    try {
      await deleteClientBlock(companyId, block.id);
      showToast('Cliente desbloqueado', 'success');
      loadBlocks();
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al desbloquear', 'error');
    }
  };

  if (!companyId) {
    return (
      <div className="client-blocks-page">
        <p>Seleccioná una empresa para gestionar bloqueos.</p>
      </div>
    );
  }

  return (
    <div className="client-blocks-page">
      <h1 className="client-blocks-page__title">Bloqueo de clientes</h1>
      <p className="client-blocks-page__intro">
        Los clientes bloqueados no pueden reservar turnos, inscribirse en lista de espera ni enviar mensajes en el chat de esta empresa.
      </p>

      <Card className="client-blocks-page__form-card">
        <h2>Bloquear cliente</h2>
        <p className="client-blocks-page__hint">Buscá al cliente por nombre o email.</p>
        <form onSubmit={handleBlock}>
          <div className="client-blocks-page__form-row cbp-form-row--top">
            <div ref={dropdownRef} className="cbp-search-wrapper">
              <input
                type="text"
                placeholder="Buscar por nombre o email..."
                value={searchQuery}
                onChange={handleSearchChange}
                autoComplete="off"
                className={`cbp-search-input${selectedClient ? ' cbp-search-input--selected' : ''}`}
              />
              {searching && (
                <div className="cbp-search-spinner">
                  Buscando...
                </div>
              )}
              {showDropdown && searchResults.length > 0 && (
                <ul className="cbp-dropdown">
                  {searchResults.map((c) => (
                    <li
                      key={c.clientId || c.id}
                      onMouseDown={() => handleSelectClient(c)}
                      className="cbp-dropdown-item"
                    >
                      <div className="cbp-dropdown-item__name">{c.clientName}</div>
                      {c.clientEmail && (
                        <div className="cbp-dropdown-item__email">{c.clientEmail}</div>
                      )}
                    </li>
                  ))}
                </ul>
              )}
            </div>
            <select
              value={blockReason}
              onChange={(e) => setBlockReason(e.target.value)}
              className="client-blocks-page__select"
            >
              <option value="MANUAL">Manual</option>
              <option value="STRIKES">Por penalizaciones</option>
            </select>
            <Button type="submit" disabled={submitting || !selectedClient}>Bloquear</Button>
          </div>
        </form>
      </Card>

      <Card className="client-blocks-page__list-card">
        <h2>Clientes bloqueados</h2>
        {loading ? (
          <LoadingSpinnerBlock size="sm" minHeight="100px" />
        ) : blocks.length === 0 ? (
          <p>No hay clientes bloqueados.</p>
        ) : (
          <ul className="client-blocks-page__list">
            {blocks.map((b) => (
              <li key={b.id} className="client-blocks-page__item">
                <div>
                  <strong>{b.clientName}</strong> (ID: {b.clientId})
                  <span className="client-blocks-page__reason"> — {b.reason === 'STRIKES' ? 'Por penalizaciones' : 'Manual'}</span>
                  <br />
                  <small>Bloqueado el {b.blockedAt ? new Date(b.blockedAt).toLocaleString('es-AR') : '-'}</small>
                  {b.unblockRequestedAt && (
                    <>
                      <br />
                      <small className="client-blocks-page__unblock-request">
                        Solicitud de desbloqueo: {b.unblockMessage || '(sin mensaje)'}
                      </small>
                    </>
                  )}
                </div>
                <Button variant="secondary" size="small" onClick={() => handleUnblock(b)}>
                  Desbloquear
                </Button>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  );
};

export default ClientBlocksPage;
