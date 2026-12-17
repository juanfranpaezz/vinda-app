import React, { useState, useEffect } from 'react';
import * as substitutionAPI from '../../services/api/substitutionAPI';
import Button from '../ui/Button';
import Card from '../ui/Card';
import Modal from '../ui/Modal';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import logger from '../../utils/logger';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './SubstitutionsManagement.css';

export const SubstitutionsManagement = () => {
  const [substitutions, setSubstitutions] = useState([]);
  const [loading, setLoading] = useState(true);
  const [showModal, setShowModal] = useState(false);
  const [form, setForm] = useState({
    originalProfessionalId: '',
    substituteProfessionalId: '',
    startDate: '',
    endDate: '',
    reason: '',
  });

  const loadData = async () => {
    try {
      setLoading(true);
      const data = await substitutionAPI.getSubstitutions();
      setSubstitutions(Array.isArray(data) ? data : []);
    } catch (err) {
      logger.error('Error al cargar suplencias', err);
      showToast('Error al cargar suplencias', 'error');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const handleCreate = async (e) => {
    e.preventDefault();
    if (!form.originalProfessionalId || !form.substituteProfessionalId || !form.startDate || !form.endDate) {
      showToast('Completá profesional titular, suplente y fechas', 'error');
      return;
    }
    try {
      await substitutionAPI.createSubstitution({
        originalProfessionalId: Number(form.originalProfessionalId),
        substituteProfessionalId: Number(form.substituteProfessionalId),
        startDate: form.startDate,
        endDate: form.endDate,
        reason: form.reason || null,
      });
      showToast('Suplencia creada', 'success');
      setShowModal(false);
      setForm({ originalProfessionalId: '', substituteProfessionalId: '', startDate: '', endDate: '', reason: '' });
      loadData();
    } catch (err) {
      showToast(err.message || 'Error al crear suplencia', 'error');
    }
  };

  const handleCancel = async (id, label) => {
    if (!(await showConfirm(`¿Cancelar suplencia "${label}"?`, { title: 'Cancelar suplencia', danger: true }))) return;
    try {
      await substitutionAPI.cancelSubstitution(id);
      showToast('Suplencia cancelada', 'success');
      loadData();
    } catch (err) {
      showToast(err.message || 'Ocurrió un error', 'error');
    }
  };

  if (loading) return <div className="substitutions-management loading"><LoadingSpinnerBlock minHeight="240px" /></div>;

  return (
    <div className="substitutions-management">
      <div className="substitutions-header">
        <h2>Suplencia de profesionales</h2>
        <Button onClick={() => setShowModal(true)}>Nueva suplencia</Button>
      </div>
      <Card className="substitutions-list-card">
        <h3>Suplencias activas</h3>
        {substitutions.length === 0 ? (
          <p className="empty">No hay suplencias activas. Creá una cuando un profesional tenga ausencia y otro lo reemplace.</p>
        ) : (
          <ul className="substitutions-list">
            {substitutions.map((s) => (
              <li key={s.id}>
                <strong>{s.substituteProfessionalName}</strong> reemplaza a <strong>{s.originalProfessionalName}</strong>
                {' '}({s.startDate} a {s.endDate}){s.reason ? ` — ${s.reason}` : ''}
                <Button variant="secondary" size="small" onClick={() => handleCancel(s.id, `${s.substituteProfessionalName} → ${s.originalProfessionalName}`)} style={{ marginLeft: '0.5rem' }}>
                  Cancelar suplencia
                </Button>
              </li>
            ))}
          </ul>
        )}
      </Card>

      {showModal && (
        <Modal isOpen title="Nueva suplencia" onClose={() => setShowModal(false)}>
          <form onSubmit={handleCreate} className="substitutions-form">
            <label>ID profesional titular *</label>
            <input type="number" min={1} value={form.originalProfessionalId} onChange={(e) => setForm((f) => ({ ...f, originalProfessionalId: e.target.value }))} required />
            <label>ID profesional suplente *</label>
            <input type="number" min={1} value={form.substituteProfessionalId} onChange={(e) => setForm((f) => ({ ...f, substituteProfessionalId: e.target.value }))} required />
            <label>Fecha inicio *</label>
            <input type="date" value={form.startDate} onChange={(e) => setForm((f) => ({ ...f, startDate: e.target.value }))} required />
            <label>Fecha fin *</label>
            <input type="date" value={form.endDate} onChange={(e) => setForm((f) => ({ ...f, endDate: e.target.value }))} required />
            <label>Motivo</label>
            <input type="text" value={form.reason} onChange={(e) => setForm((f) => ({ ...f, reason: e.target.value }))} placeholder="Opcional" />
            <div className="form-actions">
              <Button type="button" variant="secondary" onClick={() => setShowModal(false)}>Cancelar</Button>
              <Button type="submit">Crear</Button>
            </div>
          </form>
        </Modal>
      )}
    </div>
  );
};
