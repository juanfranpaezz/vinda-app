import React, { useState, useEffect } from 'react';
import {
  getStrikePolicy,
  updateStrikePolicy,
  getClientsWithStrikes,
  getClientsAtLimit,
  resetClientStrikes,
  searchClientsWithStrikes
} from '../../services/api/strikeAPI';
import Button from '../ui/Button';
import Card from '../ui/Card';
import Input from '../ui/Input';
import Modal from '../ui/Modal';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import logger from '../../utils/logger';
import { Settings, CheckCircle, XCircle, Zap } from 'lucide-react';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './StrikesManagement.css';

export const StrikesManagement = () => {
  const [policy, setPolicy] = useState(null);
  const [clients, setClients] = useState([]);
  const [loading, setLoading] = useState(true);
  const [searchTerm, setSearchTerm] = useState('');
  const [filterAtLimit, setFilterAtLimit] = useState(false);
  const [showPolicyModal, setShowPolicyModal] = useState(false);
  const [policyData, setPolicyData] = useState({
    maxStrikes: 3,
    minHoursBeforeCancel: 24,
    autoPendingApproval: true,
    resetStrikesAfterDays: null,
    membershipCancellationCausesStrike: false
  });

  useEffect(() => {
    loadData();
  }, []);

  const loadData = async () => {
    try {
      setLoading(true);
      const [policyRes, clientsRes] = await Promise.all([
        getStrikePolicy(),
        getClientsWithStrikes()
      ]);
      setPolicy(policyRes);
      setClients(clientsRes);
    } catch (error) {
      logger.error('Error loading data', error);
      showToast('Error al cargar datos de strikes', 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleSearch = async (term) => {
    setSearchTerm(term);
    if (!term.trim()) {
      loadData();
      return;
    }

    try {
      const data = await searchClientsWithStrikes(term);
      setClients(data);
    } catch (error) {
      logger.error('Error searching clients', error);
    }
  };

  const handleFilterAtLimit = async (active) => {
    setFilterAtLimit(active);
    
    try {
      if (active) {
        const data = await getClientsAtLimit();
        setClients(data);
      } else {
        const data = await getClientsWithStrikes();
        setClients(data);
      }
    } catch (error) {
      logger.error('Error filtering clients', error);
    }
  };

  const handleOpenPolicyModal = () => {
    if (policy) {
      setPolicyData({
        maxStrikes: policy.maxStrikes,
        minHoursBeforeCancel: policy.minHoursBeforeCancel,
        autoPendingApproval: policy.autoPendingApproval,
        resetStrikesAfterDays: policy.resetStrikesAfterDays ?? null,
        membershipCancellationCausesStrike: policy.membershipCancellationCausesStrike === true
      });
    }
    setShowPolicyModal(true);
  };

  const handleUpdatePolicy = async (e) => {
    e.preventDefault();
    
    try {
      const updated = await updateStrikePolicy(policyData);
      setPolicy(updated);
      setShowPolicyModal(false);
      showToast('Política de strikes actualizada exitosamente', 'success');
      loadData(); // Recargar para actualizar estados
    } catch (error) {
      logger.error('Error updating policy', error);
      showToast('Error al actualizar la política de strikes', 'error');
    }
  };

  const handleResetStrikes = async (clientId, clientName) => {
    if (!await showConfirm(`¿Está seguro de resetear los strikes de ${clientName}?`, { title: 'Resetear strikes', confirmText: 'Resetear', danger: true })) return;

    try {
      await resetClientStrikes(clientId);
      showToast(`Strikes de ${clientName} reseteados exitosamente`, 'success');
      loadData();
    } catch (error) {
      logger.error('Error resetting strikes', error);
      showToast('Error al resetear strikes', 'error');
    }
  };

  const getStrikeStatus = (strikeCount, maxStrikes) => {
    if (strikeCount >= maxStrikes) {
      return { label: 'En límite', className: 'danger' };
    } else if (strikeCount >= maxStrikes - 1) {
      return { label: 'Advertencia', className: 'warning' };
    } else if (strikeCount > 0) {
      return { label: 'Aviso', className: 'info' };
    }
    return { label: 'OK', className: 'success' };
  };

  const formatDate = (dateString) => {
    if (!dateString) return 'Nunca';
    return new Date(dateString).toLocaleDateString('es-AR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit'
    });
  };

  if (loading) {
    return <div className="loading"><LoadingSpinnerBlock minHeight="280px" /></div>;
  }

  return (
    <div className="strikes-management">
      <div className="strikes-header">
        <h2>Gestión de Strikes</h2>
        <Button onClick={handleOpenPolicyModal}>
          <Settings className="vinda-icon" size={16} /> Configurar Política
        </Button>
      </div>

      {policy && (
        <Card className="policy-card">
          <h3>Política Actual</h3>
          <div className="policy-details">
            <div className="policy-item">
              <span className="policy-label">Strikes máximos:</span>
              <span className="policy-value">{policy.maxStrikes}</span>
            </div>
            <div className="policy-item">
              <span className="policy-label">Horas mínimas de anticipación:</span>
              <span className="policy-value">
                {policy.minHoursBeforeCancel}hs
                <span className="policy-value-hint"> (cancelación con strike + umbral de última hora)</span>
              </span>
            </div>
            <div className="policy-item">
              <span className="policy-label">Aprobación automática en límite:</span>
              <span className="policy-value">
                {policy.autoPendingApproval ? <><CheckCircle className="vinda-icon" size={14} /> Sí</> : <><XCircle className="vinda-icon" size={14} /> No</>}
              </span>
            </div>
            {policy.membershipCancellationCausesStrike != null && (
              <div className="policy-item">
                <span className="policy-label">Cancelación tardía con membresía genera strike:</span>
                <span className="policy-value">
                  {policy.membershipCancellationCausesStrike ? <><CheckCircle className="vinda-icon" size={14} /> Sí</> : <><XCircle className="vinda-icon" size={14} /> No</>}
                </span>
              </div>
            )}
          </div>
        </Card>
      )}

      <div className="strikes-filters">
        <Input
          type="text"
          placeholder="Buscar clientes..."
          value={searchTerm}
          onChange={(e) => handleSearch(e.target.value)}
        />
        
        <label className="filter-checkbox">
          <input
            type="checkbox"
            checked={filterAtLimit}
            onChange={(e) => handleFilterAtLimit(e.target.checked)}
          />
          <span>Solo clientes en límite</span>
        </label>
      </div>

      <div className="clients-list">
        {clients.length === 0 ? (
          <div className="empty-state">
            {searchTerm || filterAtLimit ? (
              <p>No se encontraron clientes</p>
            ) : (
              <p>No hay clientes con strikes registrados</p>
            )}
          </div>
        ) : (
          <div className="clients-grid">
            {clients.map(client => {
              const status = getStrikeStatus(client.strikeCount, policy?.maxStrikes || 3);
              
              return (
                <Card key={client.clientId} className="client-strike-card">
                  <div className="client-header">
                    <div className="client-info">
                      <h4>{client.clientName}</h4>
                      <p className="client-email">{client.clientEmail}</p>
                    </div>
                    <span className={`strike-status ${status.className}`}>
                      {status.label}
                    </span>
                  </div>

                  <div className="strike-info">
                    <div className="strike-count">
                      <span className="count-number">{client.strikeCount}</span>
                      <span className="count-label">/ {policy?.maxStrikes || 3} strikes</span>
                    </div>

                    <div className="strike-progress">
                      <div 
                        className={`progress-bar ${status.className}`}
                        style={{ 
                          width: `${(client.strikeCount / (policy?.maxStrikes || 3)) * 100}%` 
                        }}
                      />
                    </div>
                  </div>

                  {client.lastStrikeAt && (
                    <div className="last-strike">
                      <span className="label">Último strike:</span>
                      <span className="date">{formatDate(client.lastStrikeAt)}</span>
                    </div>
                  )}

                  {client.notes && (
                    <div className="client-notes">
                      <strong>Nota:</strong> {client.notes}
                    </div>
                  )}

                  {client.strikeCount > 0 && (
                    <div className="client-actions">
                      <Button
                        variant="secondary"
                        size="small"
                        onClick={() => handleResetStrikes(client.clientId, client.clientName)}
                      >
                        Resetear Strikes
                      </Button>
                    </div>
                  )}
                </Card>
              );
            })}
          </div>
        )}
      </div>

      {showPolicyModal && (
        <Modal
          isOpen={showPolicyModal}
          onClose={() => setShowPolicyModal(false)}
          title="Configurar Política de Strikes"
        >
          <form onSubmit={handleUpdatePolicy} className="policy-form">
            <div className="form-group">
              <label htmlFor="maxStrikes">Strikes Máximos *</label>
              <Input
                id="maxStrikes"
                type="number"
                required
                min="1"
                max="10"
                value={policyData.maxStrikes}
                onChange={(e) => setPolicyData({ 
                  ...policyData, 
                  maxStrikes: parseInt(e.target.value) 
                })}
              />
              <small>Cantidad de strikes permitidos antes de requerir aprobación manual</small>
            </div>

            <div className="form-group">
              <label htmlFor="minHoursBeforeCancel">Horas mínimas de anticipación *</label>
              <Input
                id="minHoursBeforeCancel"
                type="number"
                required
                min="0"
                max="168"
                value={policyData.minHoursBeforeCancel}
                onChange={(e) => setPolicyData({ 
                  ...policyData, 
                  minHoursBeforeCancel: parseInt(e.target.value) 
                })}
              />
              <small>
                Este valor cumple dos funciones: (1) si un cliente <strong>cancela</strong> con menos de estas horas de anticipación, recibe un strike; (2) si un cliente intenta <strong>reservar</strong> un turno con menos de estas horas de anticipación, la reserva se considera de <strong>última hora</strong> (configurá el comportamiento en <Zap className="vinda-icon" size={14} /> Turnos de última hora).
              </small>
            </div>

            <div className="form-group">
              <label className="checkbox-label">
                <input
                  type="checkbox"
                  checked={policyData.autoPendingApproval}
                  onChange={(e) => setPolicyData({ 
                    ...policyData, 
                    autoPendingApproval: e.target.checked 
                  })}
                />
                <span>Requerir aprobación manual al alcanzar el límite</span>
              </label>
              <small>Los turnos de clientes en límite quedarán pendientes de aprobación</small>
            </div>

            <div className="form-group">
              <label className="checkbox-label">
                <input
                  type="checkbox"
                  checked={policyData.membershipCancellationCausesStrike}
                  onChange={(e) => setPolicyData({ 
                    ...policyData, 
                    membershipCancellationCausesStrike: e.target.checked 
                  })}
                />
                <span>Cancelación tardía de turno con membresía genera strike</span>
              </label>
              <small>Si está desactivado, el cliente solo pierde el crédito sin strike adicional.</small>
            </div>

            <div className="form-actions">
              <Button type="button" variant="secondary" onClick={() => setShowPolicyModal(false)}>
                Cancelar
              </Button>
              <Button type="submit">
                Guardar Cambios
              </Button>
            </div>
          </form>
        </Modal>
      )}
    </div>
  );
};

export default StrikesManagement;

