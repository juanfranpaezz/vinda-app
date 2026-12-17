import React, { useState, useEffect, useCallback } from 'react';
import Modal from '../ui/Modal';
import Button from '../ui/Button';
import Input from '../ui/Input';
import { showToast } from '../../utils/showToast';
import { useAuth } from '../../state/AuthContext';
import { searchWalkInClients, createWalkInClient, bookWalkIn, bookDynamicWalkIn } from '../../services/api/walkInAPI';
import { getServices } from '../../services/api/serviceAPI';
import { availabilityAPI } from '../../services/api/availabilityAPI';
import { ownerEmergencyAPI } from '../../services/api/ownerEmergencyAPI';
import LoadingSpinner from '../ui/LoadingSpinner';
import './WalkInBookingModal.css';

const STEPS = ['client', 'service', 'slot', 'confirm'];

const WalkInBookingModal = ({ isOpen, onClose, onSuccess, preselectedProfessionalId }) => {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId ?? null;

  const [step, setStep] = useState(0);
  const [loading, setLoading] = useState(false);
  const [emergencyConfig, setEmergencyConfig] = useState(null);

  // Step 1: Client
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState([]);
  const [selectedWalkIn, setSelectedWalkIn] = useState(null);
  const [isCreatingNew, setIsCreatingNew] = useState(false);
  const [newClient, setNewClient] = useState({ fullName: '', phone: '', email: '' });

  // Step 2: Service & Professional
  const [services, setServices] = useState([]);
  const [selectedServiceId, setSelectedServiceId] = useState(null);
  const [professionals, setProfessionals] = useState([]);
  const [selectedProfessionalId, setSelectedProfessionalId] = useState(preselectedProfessionalId || null);
  const [branches, setBranches] = useState([]);
  const [selectedBranchId, setSelectedBranchId] = useState(null);

  // Step 3: Slot
  const [selectedDate, setSelectedDate] = useState(new Date().toISOString().split('T')[0]);
  const [slots, setSlots] = useState([]);
  const [selectedSlot, setSelectedSlot] = useState(null);

  // Step 4: Confirm
  const [notes, setNotes] = useState('');
  const [sendEmail, setSendEmail] = useState(false);

  useEffect(() => {
    if (!isOpen) {
      resetForm();
    }
  }, [isOpen]);

  const resetForm = () => {
    setStep(0);
    setSearchQuery('');
    setSearchResults([]);
    setSelectedWalkIn(null);
    setIsCreatingNew(false);
    setNewClient({ fullName: '', phone: '', email: '' });
    setSelectedServiceId(null);
    setSelectedProfessionalId(preselectedProfessionalId || null);
    setSelectedBranchId(null);
    setSelectedDate(new Date().toISOString().split('T')[0]);
    setSlots([]);
    setSelectedSlot(null);
    setNotes('');
    setSendEmail(false);
  };

  // Step 1: Search walk-in clients
  const handleSearch = useCallback(async (query) => {
    setSearchQuery(query);
    if (query.length < 2) {
      setSearchResults([]);
      return;
    }
    try {
      const res = await searchWalkInClients(query);
      setSearchResults(res.data || []);
    } catch {
      setSearchResults([]);
    }
  }, []);

  const handleSelectWalkIn = (walkIn) => {
    setSelectedWalkIn(walkIn);
    setIsCreatingNew(false);
    setStep(1);
  };

  const handleCreateNew = async () => {
    if (!newClient.fullName.trim()) {
      showToast('El nombre es obligatorio', 'error');
      return;
    }
    setLoading(true);
    try {
      const res = await createWalkInClient({
        fullName: newClient.fullName.trim(),
        phone: newClient.phone?.trim() || null,
        email: newClient.email?.trim() || null,
      });
      setSelectedWalkIn(res.data);
      setIsCreatingNew(false);
      setStep(1);
      showToast('Cliente creado', 'success');
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al crear cliente', 'error');
    } finally {
      setLoading(false);
    }
  };

  // Step 2: Load services
  useEffect(() => {
    if (step === 1) {
      getServices().then(res => {
        const data = res.data?.content || res.data || [];
        setServices(Array.isArray(data) ? data : []);
      }).catch(() => setServices([]));
    }
  }, [step]);

  const handleServiceSelect = async (serviceId) => {
    setSelectedServiceId(serviceId);
    if (selectedBranchId) {
      try {
        const res = await availabilityAPI.getBranchProfessionals(selectedBranchId, serviceId);
        setProfessionals(res || []);
      } catch {
        setProfessionals([]);
      }
    }
  };

  // Step 3: Load available slots
  const loadSlots = useCallback(async () => {
    if (!selectedBranchId || !selectedServiceId || !selectedDate) return;
    setLoading(true);
    try {
      const profId = selectedProfessionalId || null;
      const endDate = selectedDate;
      const res = await availabilityAPI.getBranchServiceAvailability(
        selectedBranchId, selectedServiceId, profId, selectedDate, endDate
      );
      const slotList = res?.slots || res || [];
      setSlots(Array.isArray(slotList) ? slotList : []);
    } catch {
      setSlots([]);
    } finally {
      setLoading(false);
    }
  }, [selectedBranchId, selectedServiceId, selectedProfessionalId, selectedDate]);

  useEffect(() => {
    if (step === 2) loadSlots();
  }, [step, selectedDate, loadSlots]);

  // Step 4: Confirm booking
  const handleConfirm = async () => {
    if (!selectedSlot || !selectedWalkIn) return;
    setLoading(true);
    try {
      const isDynamicSlot = !selectedSlot.appointmentId && !selectedSlot.id;
      let res;
      if (isDynamicSlot && selectedProfessionalId) {
        res = await bookDynamicWalkIn({
          walkInClientId: selectedWalkIn.id,
          serviceId: selectedServiceId,
          branchId: selectedBranchId,
          professionalId: selectedProfessionalId,
          date: selectedSlot.date || selectedDate,
          time: selectedSlot.time,
          notes: notes || null,
          sendEmailConfirmation: sendEmail && !!selectedWalkIn.email,
        });
      } else {
        res = await bookWalkIn({
          walkInClientId: selectedWalkIn.id,
          appointmentId: selectedSlot.appointmentId || selectedSlot.id,
          notes: notes || null,
          sendEmailConfirmation: sendEmail && !!selectedWalkIn.email,
        });
      }
      showToast('Turno agendado correctamente', 'success');
      onSuccess?.(res.data);
      onClose();
    } catch (err) {
      const msg = err?.response?.data?.message || err?.message || 'Error al agendar turno';
      if (msg.includes('ya fue reservado') || msg.includes('se superpone')) {
        showToast('Este horario ya fue tomado. Refrescá los horarios disponibles.', 'error');
        loadSlots();
      } else {
        showToast(msg, 'error');
      }
    } finally {
      setLoading(false);
    }
  };

  const canGoNext = () => {
    switch (step) {
      case 0: return !!selectedWalkIn;
      case 1: return !!selectedServiceId && !!selectedBranchId;
      case 2: return !!selectedSlot;
      case 3: return true;
      default: return false;
    }
  };

  const selectedService = services.find(s => s.id === selectedServiceId);

  const renderStep = () => {
    switch (step) {
      case 0:
        return (
          <div className="walkin-step">
            <h4>¿Para quién es el turno?</h4>
            <Input
              placeholder="Buscar por nombre, teléfono o email..."
              value={searchQuery}
              onChange={(e) => handleSearch(e.target.value)}
            />
            {searchResults.length > 0 && (
              <div className="walkin-results">
                {searchResults.map(w => (
                  <div key={w.id} className="walkin-result-item" onClick={() => handleSelectWalkIn(w)}>
                    <span className="walkin-result-name">{w.fullName}</span>
                    {w.phone && <span className="walkin-result-detail">{w.phone}</span>}
                    {w.email && <span className="walkin-result-detail">{w.email}</span>}
                  </div>
                ))}
              </div>
            )}
            {!isCreatingNew && (
              <button className="walkin-create-link" onClick={() => setIsCreatingNew(true)}>
                + Crear cliente nuevo
              </button>
            )}
            {isCreatingNew && (
              <div className="walkin-new-client-form">
                <Input
                  placeholder="Nombre *"
                  value={newClient.fullName}
                  onChange={(e) => setNewClient(prev => ({ ...prev, fullName: e.target.value }))}
                />
                <Input
                  placeholder="Teléfono"
                  value={newClient.phone}
                  onChange={(e) => setNewClient(prev => ({ ...prev, phone: e.target.value }))}
                />
                <Input
                  placeholder="Email"
                  type="email"
                  value={newClient.email}
                  onChange={(e) => setNewClient(prev => ({ ...prev, email: e.target.value }))}
                />
                <Button onClick={handleCreateNew} disabled={loading}>
                  {loading ? 'Creando...' : 'Crear y continuar'}
                </Button>
              </div>
            )}
          </div>
        );

      case 1:
        return (
          <div className="walkin-step">
            <h4>Servicio y profesional</h4>
            <div className="walkin-field-group">
              <label>Sucursal</label>
              <select
                value={selectedBranchId || ''}
                onChange={(e) => {
                  setSelectedBranchId(Number(e.target.value));
                  setSelectedProfessionalId(null);
                }}
                className="walkin-select"
              >
                <option value="">Seleccionar sucursal</option>
                {branches.map(b => (
                  <option key={b.id} value={b.id}>{b.name}</option>
                ))}
              </select>
            </div>
            <div className="walkin-field-group">
              <label>Servicio</label>
              <select
                value={selectedServiceId || ''}
                onChange={(e) => handleServiceSelect(Number(e.target.value))}
                className="walkin-select"
              >
                <option value="">Seleccionar servicio</option>
                {services.map(s => (
                  <option key={s.id} value={s.id}>{s.name} ({s.durationMinutes} min)</option>
                ))}
              </select>
            </div>
            {professionals.length > 0 && (
              <div className="walkin-field-group">
                <label>Profesional</label>
                <select
                  value={selectedProfessionalId || ''}
                  onChange={(e) => setSelectedProfessionalId(e.target.value ? Number(e.target.value) : null)}
                  className="walkin-select"
                >
                  <option value="">Cualquier profesional</option>
                  {professionals.map(p => (
                    <option key={p.id} value={p.id}>{p.fullName || p.name}</option>
                  ))}
                </select>
              </div>
            )}
          </div>
        );

      case 2:
        return (
          <div className="walkin-step">
            <h4>Fecha y horario</h4>
            <Input
              type="date"
              value={selectedDate}
              onChange={(e) => {
                setSelectedDate(e.target.value);
                setSelectedSlot(null);
              }}
            />
            {loading && (
              <div className="walkin-loading" style={{ display: 'flex', justifyContent: 'center', padding: '0.75rem' }}>
                <LoadingSpinner size="sm" />
              </div>
            )}
            {!loading && slots.length === 0 && (
              <p className="walkin-empty">No hay turnos disponibles para esta fecha.</p>
            )}
            <div className="walkin-slots-grid">
              {slots.map((slot, idx) => (
                <button
                  key={slot.appointmentId || slot.id || idx}
                  className={`walkin-slot-btn ${selectedSlot === slot ? 'selected' : ''}`}
                  onClick={() => setSelectedSlot(slot)}
                >
                  <span className="walkin-slot-time">
                    {slot.startTime?.substring(0, 5)} - {slot.endTime?.substring(0, 5)}
                  </span>
                  {slot.professionalName && (
                    <span className="walkin-slot-prof">{slot.professionalName}</span>
                  )}
                  {slot.availableSpaces != null && slot.availableSpaces > 0 && (
                    <span className="walkin-slot-spaces">{slot.availableSpaces} lugar(es)</span>
                  )}
                </button>
              ))}
            </div>
          </div>
        );

      case 3: {
        const startTimeStr = selectedSlot?.startTime?.substring(0, 5) || '00:00';
        const startAt = new Date(selectedDate + 'T' + startTimeStr + ':00');
        const diffHours = (startAt - new Date()) / (1000 * 60 * 60);
        const isEmergency = emergencyConfig?.allowEmergencyBooking
          && emergencyConfig?.minHoursBeforeCancel != null
          && diffHours < emergencyConfig.minHoursBeforeCancel;

        return (
          <div className="walkin-step">
            <h4>Confirmar turno</h4>
            {isEmergency && (
              <div
                className="walkin-emergency-banner"
                style={{
                  marginBottom: '1rem', padding: '0.75rem 1rem', background: '#fff7ed', border: '1px solid #f97316',
                  borderRadius: '8px', fontSize: '0.875rem', color: '#9a3412',
                }}
                data-testid="walkin-ultima-hora-banner"
              >
                <strong> Turno de última hora.</strong>
                {' '}
                {emergencyConfig?.emergencySurcharge != null && Number(emergencyConfig.emergencySurcharge) > 0
                  ? `Normalmente tiene un sobrecosto de $${Number(emergencyConfig.emergencySurcharge).toLocaleString('es-AR', { minimumFractionDigits: 2 })}.`
                  : 'La empresa aplica su política para estos turnos.'}
              </div>
            )}
            <div className="walkin-confirm-summary">
              <div className="walkin-confirm-row">
                <span>Cliente:</span>
                <strong>{selectedWalkIn?.fullName}</strong>
              </div>
              {selectedWalkIn?.phone && (
                <div className="walkin-confirm-row">
                  <span>Teléfono:</span>
                  <strong>{selectedWalkIn.phone}</strong>
                </div>
              )}
              <div className="walkin-confirm-row">
                <span>Servicio:</span>
                <strong>{selectedService?.name}</strong>
              </div>
              <div className="walkin-confirm-row">
                <span>Fecha:</span>
                <strong>{selectedDate}</strong>
              </div>
              <div className="walkin-confirm-row">
                <span>Horario:</span>
                <strong>{selectedSlot?.startTime?.substring(0, 5)} - {selectedSlot?.endTime?.substring(0, 5)}</strong>
              </div>
              {selectedSlot?.professionalName && (
                <div className="walkin-confirm-row">
                  <span>Profesional:</span>
                  <strong>{selectedSlot.professionalName}</strong>
                </div>
              )}
            </div>
            <div className="walkin-field-group">
              <label>Notas (opcional)</label>
              <textarea
                className="walkin-textarea"
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                placeholder="Observaciones sobre el turno..."
                rows={2}
              />
            </div>
            {selectedWalkIn?.email && (
              <label className="walkin-checkbox-label">
                <input
                  type="checkbox"
                  checked={sendEmail}
                  onChange={(e) => setSendEmail(e.target.checked)}
                />
                Enviar confirmación por email a {selectedWalkIn.email}
              </label>
            )}
          </div>
        );
      }

      default:
        return null;
    }
  };

  // Load branches when modal opens
  useEffect(() => {
    if (isOpen) {
      import('../../services/api/ownerAPI').then(({ ownerAPI }) => {
        if (ownerAPI?.getBranches) {
          ownerAPI.getBranches().then(res => {
            const data = res?.content || res || [];
            setBranches(Array.isArray(data) ? data : []);
          }).catch(() => setBranches([]));
        }
      });
    }
  }, [isOpen]);

  // Cargar config de turno de última hora para aviso informativo (opción A)
  useEffect(() => {
    if (!isOpen || !companyId) return;
    ownerEmergencyAPI.getEmergencyConfig(companyId).then(res => {
      setEmergencyConfig(res || null);
    }).catch(() => setEmergencyConfig(null));
  }, [isOpen, companyId]);

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={`Agendar turno — ${STEPS[step] === 'client' ? 'Cliente' : STEPS[step] === 'service' ? 'Servicio' : STEPS[step] === 'slot' ? 'Horario' : 'Confirmar'}`}
      footer={
        <div className="walkin-footer">
          {step > 0 && (
            <Button variant="secondary" onClick={() => setStep(step - 1)}>
              Anterior
            </Button>
          )}
          {step < 3 ? (
            <Button onClick={() => setStep(step + 1)} disabled={!canGoNext()}>
              Siguiente
            </Button>
          ) : (
            <Button onClick={handleConfirm} disabled={loading}>
              {loading ? 'Agendando...' : 'Confirmar turno'}
            </Button>
          )}
        </div>
      }
    >
      {renderStep()}
    </Modal>
  );
};

export default WalkInBookingModal;
