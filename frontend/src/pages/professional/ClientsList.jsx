import React, { useState, useEffect, useRef, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { useProfessional } from '../../state/ProfessionalContext';
import Button from '../../components/ui/Button';
import Card from '../../components/ui/Card';
import Input from '../../components/ui/Input';
import Modal from '../../components/ui/Modal';
import { formatDate, formatDateTime } from '../../utils/dateUtils';
import { showToast } from '../../utils/showToast';
import { professionalAPI } from '../../services/api/professionalAPI';
import './ClientsList.css';

const DEBOUNCE_MS = 350;

const ClientsList = () => {
  const navigate = useNavigate();
  const { clients: contextClients, addClient } = useProfessional();
  const [searchTerm, setSearchTerm] = useState('');
  const [serverClients, setServerClients] = useState(null); // null = use context fallback
  const [searching, setSearching] = useState(false);
  const debounceRef = useRef(null);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [formData, setFormData] = useState({
    email: '',
    fullName: '',
    phone: '',
    internalNotes: '',
  });

  // N-34: Debounced server-side search
  const fetchWithSearch = useCallback(async (term) => {
    setSearching(true);
    try {
      const params = { page: 0, size: 100 };
      if (term) params.search = term;
      const res = await professionalAPI.getClients(params);
      // Backend returns PageResponseDTO; extract content array
      const items = Array.isArray(res) ? res : (res?.content ?? []);
      setServerClients(items);
    } catch {
      // On error, fall back to context clients
      setServerClients(null);
    } finally {
      setSearching(false);
    }
  }, []);

  useEffect(() => {
    if (debounceRef.current) clearTimeout(debounceRef.current);
    debounceRef.current = setTimeout(() => {
      fetchWithSearch(searchTerm.trim());
    }, DEBOUNCE_MS);
    return () => clearTimeout(debounceRef.current);
  }, [searchTerm, fetchWithSearch]);

  // Use server results when available, otherwise fall back to context (initial load)
  const filteredClients = serverClients !== null
    ? serverClients
    : (Array.isArray(contextClients) ? contextClients : []);

  const handleChange = (e) => {
    setFormData({
      ...formData,
      [e.target.name]: e.target.value,
    });
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    try {
      // Pass all form fields. The backend will use fullName and phone to fill
      // in the client's profile if those fields are currently empty.
      await addClient(
        formData.email,
        formData.internalNotes || null,
        formData.fullName || null,
        formData.phone || null,
      );
      setIsModalOpen(false);
      setFormData({
        email: '',
        fullName: '',
        phone: '',
        internalNotes: '',
      });
      showToast('Cliente vinculado correctamente', 'success');
    } catch (error) {
      showToast('Error al vincular cliente: ' + (error.message || 'Error desconocido'), 'error');
    }
  };

  return (
    <div className="clist-container">
      <div className="clist-header">
        <h1 className="clist-title">Mis Clientes</h1>
        <Button onClick={() => setIsModalOpen(true)}>Nuevo Cliente</Button>
      </div>

      <div className="clist-search">
        <Input
          label="Buscar cliente"
          name="search"
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
          placeholder="Buscar por nombre o email..."
        />
        {searching && (
          <p className="clist-searching">
            Buscando...
          </p>
        )}
      </div>

      {filteredClients.length === 0 ? (
        <Card>
          <div className="clist-empty">
            <p>No hay clientes para mostrar</p>
          </div>
        </Card>
      ) : (
        <div className="clist-grid">
          {filteredClients.map((client) => (
            <Card
              key={client.clientId || client.ClientId}
              title={client.fullName}
              subtitle={client.email}
              hover
              onClick={() => navigate(`/professional/clients/${client.clientId || client.ClientId}`)}
              actions={
                <Button
                  variant="secondary"
                  onClick={(e) => {
                    e.stopPropagation();
                    navigate(`/professional/clients/${client.clientId || client.ClientId}`);
                  }}
                >
                  Ver Detalle
                </Button>
              }
            >
              <div className="clist-card-body">
                <p className="clist-card-row">
                  <strong>Teléfono:</strong>{' '}
                  {client.phone
                    ? <a href={`tel:${client.phone}`} className="clist-phone-link">{client.phone}</a>
                    : '-'}
                </p>
                {client.nextAppointmentDate && (
                  <p className="clist-card-row">
                    <strong>Próximo turno:</strong> {formatDateTime(client.nextAppointmentDate)}
                  </p>
                )}
              </div>
            </Card>
          ))}
        </div>
      )}

      <Modal
        isOpen={isModalOpen}
        onClose={() => setIsModalOpen(false)}
        title="Nuevo Cliente"
        footer={
          <div className="clist-modal-footer">
            <Button variant="secondary" onClick={() => setIsModalOpen(false)}>
              Cancelar
            </Button>
            <Button onClick={handleSubmit}>Guardar</Button>
          </div>
        }
      >
        <form onSubmit={handleSubmit}>
          <Input
            label="Email"
            type="email"
            name="email"
            value={formData.email}
            onChange={handleChange}
            required
          />
          <Input
            label="Nombre completo"
            name="fullName"
            value={formData.fullName}
            onChange={handleChange}
            required
          />
          <Input
            label="Teléfono"
            type="tel"
            name="phone"
            value={formData.phone}
            onChange={handleChange}
          />
          <div className="clist-notes-field">
            <label className="clist-notes-label">
              Notas internas
            </label>
            <textarea
              name="internalNotes"
              value={formData.internalNotes}
              onChange={handleChange}
              className="clist-textarea"
              rows="3"
            />
          </div>
        </form>
      </Modal>
    </div>
  );
};

export default ClientsList;
