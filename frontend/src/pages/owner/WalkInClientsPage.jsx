import React, { useState, useEffect, useCallback } from 'react';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import Input from '../../components/ui/Input';
import { showToast } from '../../utils/showToast';
import { listWalkInClients, searchWalkInClients, updateWalkInClient } from '../../services/api/walkInAPI';
import WalkInBookingModal from '../../components/owner/WalkInBookingModal';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import './WalkInClientsPage.css';

const MATCH_STATUS_LABELS = {
  UNRESOLVED: 'Sin vincular',
  LINKED: 'Vinculado',
  DECLINED: 'Rechazado',
};

const WalkInClientsPage = () => {
  const [clients, setClients] = useState([]);
  const [loading, setLoading] = useState(true);
  const [searchTerm, setSearchTerm] = useState('');
  const [editingId, setEditingId] = useState(null);
  const [editForm, setEditForm] = useState({ fullName: '', phone: '', email: '', notes: '' });
  const [showWalkInModal, setShowWalkInModal] = useState(false);

  const loadClients = useCallback(async () => {
    setLoading(true);
    try {
      const res = searchTerm.length >= 2
        ? await searchWalkInClients(searchTerm)
        : await listWalkInClients();
      setClients(res.data || []);
    } catch {
      showToast('Error al cargar clientes', 'error');
    } finally {
      setLoading(false);
    }
  }, [searchTerm]);

  useEffect(() => {
    const timer = setTimeout(loadClients, 300);
    return () => clearTimeout(timer);
  }, [loadClients]);

  const handleEdit = (client) => {
    setEditingId(client.id);
    setEditForm({
      fullName: client.fullName,
      phone: client.phone || '',
      email: client.email || '',
      notes: client.notes || '',
    });
  };

  const handleSaveEdit = async () => {
    try {
      await updateWalkInClient(editingId, {
        fullName: editForm.fullName,
        phone: editForm.phone || null,
        email: editForm.email || null,
        notes: editForm.notes || null,
      });
      showToast('Cliente actualizado', 'success');
      setEditingId(null);
      loadClients();
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al actualizar', 'error');
    }
  };

  const getStatusBadgeClass = (status) => {
    switch (status) {
      case 'LINKED': return 'walkin-status-badge linked';
      case 'DECLINED': return 'walkin-status-badge declined';
      default: return 'walkin-status-badge unresolved';
    }
  };

  return (
    <div className="walkin-clients-page">
      <div className="walkin-clients-header">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: '0.75rem' }}>
          <div>
            <h2>Clientes presenciales</h2>
            <p className="walkin-clients-subtitle">
              Clientes registrados manualmente que no tienen cuenta en VINDA.
            </p>
          </div>
          <Button onClick={() => setShowWalkInModal(true)} data-testid="btn-nuevo-turno-presencial">
            Nuevo turno presencial
          </Button>
        </div>
      </div>

      <WalkInBookingModal
        isOpen={showWalkInModal}
        onClose={() => setShowWalkInModal(false)}
        onSuccess={() => { setShowWalkInModal(false); loadClients(); }}
      />

      <div className="walkin-clients-search">
        <Input
          placeholder="Buscar por nombre, teléfono o email..."
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
        />
      </div>

      {loading ? (
        <div className="walkin-clients-loading">
          <LoadingSpinnerBlock minHeight="180px" />
        </div>
      ) : clients.length === 0 ? (
        <Card>
          <p className="walkin-clients-empty">
            {searchTerm ? 'No se encontraron clientes.' : 'Todavía no hay clientes presenciales registrados.'}
          </p>
        </Card>
      ) : (
        <div className="walkin-clients-list">
          {clients.map(client => (
            <Card key={client.id} className="walkin-client-card">
              {editingId === client.id ? (
                <div className="walkin-client-edit">
                  <Input
                    placeholder="Nombre"
                    value={editForm.fullName}
                    onChange={(e) => setEditForm(prev => ({ ...prev, fullName: e.target.value }))}
                  />
                  <Input
                    placeholder="Teléfono"
                    value={editForm.phone}
                    onChange={(e) => setEditForm(prev => ({ ...prev, phone: e.target.value }))}
                  />
                  <Input
                    placeholder="Email"
                    value={editForm.email}
                    onChange={(e) => setEditForm(prev => ({ ...prev, email: e.target.value }))}
                  />
                  <textarea
                    className="walkin-edit-notes"
                    placeholder="Notas"
                    value={editForm.notes}
                    onChange={(e) => setEditForm(prev => ({ ...prev, notes: e.target.value }))}
                    rows={2}
                  />
                  <div className="walkin-edit-actions">
                    <Button onClick={handleSaveEdit}>Guardar</Button>
                    <Button variant="secondary" onClick={() => setEditingId(null)}>Cancelar</Button>
                  </div>
                </div>
              ) : (
                <div className="walkin-client-info">
                  <div className="walkin-client-main">
                    <span className="walkin-client-name">{client.fullName}</span>
                    <span className={getStatusBadgeClass(client.matchStatus)}>
                      {MATCH_STATUS_LABELS[client.matchStatus] || client.matchStatus}
                    </span>
                  </div>
                  <div className="walkin-client-details">
                    {client.phone && <span>Tel: {client.phone}</span>}
                    {client.email && <span>Email: {client.email}</span>}
                    {client.notes && <span className="walkin-client-notes">{client.notes}</span>}
                  </div>
                  <div className="walkin-client-meta">
                    <span>Creado: {new Date(client.createdAt).toLocaleDateString('es-AR')}</span>
                    {client.createdByUserName && <span>Por: {client.createdByUserName}</span>}
                  </div>
                  {client.matchStatus !== 'LINKED' && (
                    <div className="walkin-client-actions">
                      <Button variant="secondary" size="small" onClick={() => handleEdit(client)}>
                        Editar
                      </Button>
                    </div>
                  )}
                </div>
              )}
            </Card>
          ))}
        </div>
      )}
    </div>
  );
};

export default WalkInClientsPage;
