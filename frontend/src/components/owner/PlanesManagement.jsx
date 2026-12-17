import React, { useState, useEffect } from 'react';
import * as creditPackageAPI from '../../services/api/creditPackageAPI';
import { getServices } from '../../services/api/serviceAPI';
import Button from '../ui/Button';
import Card from '../ui/Card';
import Modal from '../ui/Modal';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import logger from '../../utils/logger';
import LoadingSpinner, { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './PlanesManagement.css';

export const PlanesManagement = () => {
  const [packages, setPackages] = useState([]);
  const [clientPackages, setClientPackages] = useState([]);
  const [services, setServices] = useState([]);
  const [loading, setLoading] = useState(true);
  const [showModal, setShowModal] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [servicesLoading, setServicesLoading] = useState(false);
  const [addServiceId, setAddServiceId] = useState('');
  const [addCreditCost, setAddCreditCost] = useState(1);
  const [submitting, setSubmitting] = useState(false);
  const [form, setForm] = useState({
    name: '',
    description: '',
    totalCredits: 10,
    price: 0,
    currency: 'ARS',
    validityDays: 30,
    coveredServices: [],
  });

  const loadData = async () => {
    try {
      setLoading(true);
      const [pkgs, clients] = await Promise.all([
        creditPackageAPI.getPackages(),
        creditPackageAPI.getClientPackages(),
      ]);
      setPackages(Array.isArray(pkgs) ? pkgs : []);
      setClientPackages(Array.isArray(clients) ? clients : []);
    } catch (err) {
      logger.error('Error al cargar planes', err);
      showToast('Error al cargar planes', 'error');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  useEffect(() => {
    if (showModal) {
      setServicesLoading(true);
      getServices()
        .then((data) => setServices(Array.isArray(data) ? data : []))
        .catch(() => setServices([]))
        .finally(() => setServicesLoading(false));
    }
  }, [showModal]);

  const openCreate = () => {
    setEditingId(null);
    setForm({ name: '', description: '', totalCredits: 10, price: 0, currency: 'ARS', validityDays: 30, coveredServices: [] });
    setShowModal(true);
  };

  const openEdit = async (id) => {
    try {
      const pkg = await creditPackageAPI.getPackageById(id);
      setEditingId(id);
      setForm({
        name: pkg.name || '',
        description: pkg.description || '',
        totalCredits: pkg.totalCredits ?? 10,
        price: pkg.price ?? 0,
        currency: pkg.currency || 'ARS',
        validityDays: pkg.validityDays ?? 30,
        coveredServices: (pkg.coveredServices || []).map((s) => ({ serviceId: s.serviceId, creditCost: s.creditCost ?? 1 })),
      });
      setShowModal(true);
    } catch (err) {
      showToast(err.message || 'Error al cargar paquete', 'error');
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (submitting) return;
    if (!form.name.trim() || form.totalCredits < 1 || form.coveredServices.length === 0) {
      showToast('Completá nombre, créditos y al menos un servicio', 'error');
      return;
    }
    const payload = {
      name: form.name,
      description: form.description || null,
      totalCredits: form.totalCredits,
      price: form.price,
      currency: form.currency,
      validityDays: form.validityDays,
      coveredServices: form.coveredServices.map((s) => ({ serviceId: s.serviceId, creditCost: s.creditCost })),
    };
    setSubmitting(true);
    try {
      if (editingId) {
        await creditPackageAPI.updatePackage(editingId, payload);
        showToast('Paquete actualizado', 'success');
      } else {
        await creditPackageAPI.createPackage(payload);
        showToast('Paquete creado', 'success');
      }
      setShowModal(false);
      setEditingId(null);
      setForm({ name: '', description: '', totalCredits: 10, price: 0, currency: 'ARS', validityDays: 30, coveredServices: [] });
      loadData();
    } catch (err) {
      showToast(err.message || (editingId ? 'Error al actualizar paquete' : 'Error al crear paquete'), 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const handleDeactivate = async (id, name) => {
    if (!(await showConfirm(`¿Desactivar el paquete "${name}"?`, { title: 'Desactivar', danger: true }))) return;
    try {
      await creditPackageAPI.deactivatePackage(id);
      showToast('Paquete desactivado', 'success');
      loadData();
    } catch (err) {
      showToast(err.message || 'Error al desactivar', 'error');
    }
  };

  const handleMarkPaid = async (clientPackageId) => {
    try {
      await creditPackageAPI.markClientPackagePaid(clientPackageId);
      showToast('Marcado como pagado', 'success');
      loadData();
    } catch (err) {
      showToast(err.message || 'Ocurrió un error', 'error');
    }
  };

  if (loading) return <div className="planes-management loading"><LoadingSpinnerBlock minHeight="240px" /></div>;

  return (
    <div className="planes-management" data-testid="planes-management">
      <div className="planes-header">
        <h2>Planes / Paquetes de créditos</h2>
        <Button onClick={openCreate} data-testid="btn-new-package">Nuevo paquete</Button>
      </div>

      <Card className="planes-list-card">
        <h3>Paquetes activos</h3>
        {packages.length === 0 ? (
          <p className="empty">No hay paquetes. Creá uno para que los clientes puedan comprar créditos.</p>
        ) : (
          <ul className="packages-list">
            {packages.map((p) => (
              <li key={p.id}>
                <strong>{p.name}</strong> — {p.totalCredits} créditos, {p.currency} {p.price}, vigencia {p.validityDays} días
                <Button variant="secondary" size="small" onClick={() => openEdit(p.id)} className="pm-btn-ml">
                  Editar
                </Button>
                <Button variant="secondary" size="small" onClick={() => handleDeactivate(p.id, p.name)} className="pm-btn-ml">
                  Desactivar
                </Button>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card className="client-packages-card">
        <h3>Paquetes comprados por clientes</h3>
        {clientPackages.length === 0 ? (
          <p className="empty">Ningún cliente ha comprado paquetes aún.</p>
        ) : (
          <div className="client-packages-grid">
            {clientPackages.map((cp) => {
              const expired = cp.isExpired || (cp.expirationDate && new Date(cp.expirationDate) < new Date());
              const statusLabel = !cp.isPaid ? 'No pagado' : expired ? 'Vencido' : cp.isActive ? 'Activo' : 'Inactivo';
              const statusClass = !cp.isPaid ? 'badge-warning' : expired ? 'badge-danger' : cp.isActive ? 'badge-success' : 'badge-muted';
              return (
                <div key={cp.id} className="client-package-card">
                  <div className="cp-header">
                    <strong className="cp-client-name">{cp.clientName}</strong>
                    <span className={`cp-badge ${statusClass}`}>{statusLabel}</span>
                  </div>
                  <div className="cp-plan-name">{cp.creditPackageName}</div>
                  <div className="cp-credits">
                    <span className="cp-credits-bar">
                      <span className="cp-credits-fill" style={{ width: `${cp.totalCredits > 0 ? Math.round((cp.remainingCredits / cp.totalCredits) * 100) : 0}%` }} />
                    </span>
                    <span className="cp-credits-text">{cp.remainingCredits}/{cp.totalCredits} créditos</span>
                  </div>
                  <div className="cp-meta">
                    {cp.expirationDate && <span>Vence: {new Date(cp.expirationDate).toLocaleDateString('es-AR')}</span>}
                    {cp.autoRenew && <span className="cp-badge badge-info">Auto-renovación</span>}
                  </div>
                  {!cp.isPaid && (
                    <div className="cp-actions">
                      <Button variant="primary" size="small" onClick={() => handleMarkPaid(cp.id)}>Marcar pagado</Button>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </Card>

      {showModal && (
        <Modal isOpen title={editingId ? 'Editar paquete de créditos' : 'Nuevo paquete de créditos'} onClose={() => { setShowModal(false); setEditingId(null); }}>
          <form onSubmit={handleSubmit} className="planes-form" data-testid="modal-new-package">
            <label>Nombre *</label>
            <input value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} required />
            <label>Descripción</label>
            <textarea value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} />
            <label>Créditos totales *</label>
            <input type="number" min={1} value={form.totalCredits} onChange={(e) => setForm((f) => ({ ...f, totalCredits: Number(e.target.value) || 1 }))} />
            <label>Precio *</label>
            <input type="number" min={0} step={0.01} value={form.price} onChange={(e) => setForm((f) => ({ ...f, price: Number(e.target.value) || 0 }))} />
            <label>Moneda</label>
            <input value={form.currency} onChange={(e) => setForm((f) => ({ ...f, currency: e.target.value }))} />
            <label>Vigencia (días) *</label>
            <input type="number" min={1} value={form.validityDays} onChange={(e) => setForm((f) => ({ ...f, validityDays: Number(e.target.value) || 30 }))} />
            <label>Servicios cubiertos (costo en créditos) *</label>
            {form.coveredServices.length > 0 && (
              <ul className="covered-services-list">
                {form.coveredServices.map((s, i) => (
                  <li key={`${s.serviceId}-${i}`}>
                    {services.find((sv) => sv.id === s.serviceId)?.name ?? s.serviceId} — {s.creditCost} crédito(s)
                    <button type="button" onClick={() => setForm((f) => ({ ...f, coveredServices: f.coveredServices.filter((_, j) => j !== i) }))}>Quitar</button>
                  </li>
                ))}
              </ul>
            )}
            {servicesLoading && <div className="form-hint pm-loading-hint"><LoadingSpinner size="sm" /></div>}
            {!servicesLoading && services.length > 0 && (
              <div className="add-service-row">
                <select value={addServiceId} onChange={(e) => setAddServiceId(e.target.value)}>
                  <option value="">Elegir servicio</option>
                  {services.filter((s) => !form.coveredServices.some((c) => c.serviceId === s.id)).map((s) => (
                    <option key={s.id} value={s.id}>{s.name}</option>
                  ))}
                </select>
                <input type="number" min={1} value={addCreditCost} onChange={(e) => setAddCreditCost(Number(e.target.value) || 1)} placeholder="Créditos" className="pm-credits-input" />
                <Button type="button" variant="secondary" size="small" onClick={() => {
                  if (!addServiceId) return;
                  setForm((f) => ({ ...f, coveredServices: [...f.coveredServices, { serviceId: Number(addServiceId), creditCost: addCreditCost }] }));
                  setAddServiceId('');
                  setAddCreditCost(1);
                }}>Agregar</Button>
              </div>
            )}
            {!servicesLoading && services.length === 0 && (
              <p className="form-hint form-hint-warning">No hay servicios cargados. Creá al menos uno en <strong>Servicios</strong> para poder agregar servicios al paquete.</p>
            )}
            <div className="form-actions">
              <Button type="button" variant="secondary" onClick={() => { setShowModal(false); setEditingId(null); }}>Cancelar</Button>
              <Button type="submit" disabled={submitting}>{submitting ? 'Guardando…' : (editingId ? 'Guardar' : 'Crear')}</Button>
            </div>
          </form>
        </Modal>
      )}
    </div>
  );
};
