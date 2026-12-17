import React, { useState, useEffect, useCallback } from 'react';
import Card from '../ui/Card';
import Button from '../ui/Button';
import LoadingSpinner from '../ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import {
  getOwnerLoyaltyProgram,
  upsertLoyaltyProgram,
  getOwnerLoyaltyCards,
  redeemLoyaltyCard,
} from '../../services/api/loyaltyAPI';
import { formatDate } from '../../utils/dateUtils';
import './LoyaltyManagement.css';

const FILTER_OPTIONS = [
  { value: 'all', label: 'Todas' },
  { value: 'active', label: 'En progreso' },
  { value: 'completed', label: 'Completadas (sin canjear)' },
  { value: 'redeemed', label: 'Canjeadas' },
];

const StampDots = ({ current, required }) => {
  const total = Math.max(required ?? 10, 1);
  const filled = Math.min(current ?? 0, total);
  return (
    <div className="stamp-dots" aria-label={`${filled} de ${total} sellos`}>
      {Array.from({ length: total }).map((_, i) => (
        <span
          key={i}
          className={`stamp-dot${i < filled ? ' filled' : ''}`}
          title={i < filled ? 'Sello completado' : 'Sello pendiente'}
        >
          {i < filled ? '' : ''}
        </span>
      ))}
    </div>
  );
};

const CardBadge = ({ card }) => {
  if (card.redeemed) return <span className="lc-badge badge-muted">Canjeada</span>;
  if (card.completed) return <span className="lc-badge badge-success">Completada</span>;
  return <span className="lc-badge badge-info">En progreso</span>;
};

export const LoyaltyManagement = () => {
  const [program, setProgram] = useState(null);
  const [cards, setCards] = useState([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [filter, setFilter] = useState('all');
  const [form, setForm] = useState({
    requiredStamps: 10,
    rewardDescription: '',
    expirationDays: '',
    noExpiration: true,
    active: true,
  });

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const [prog, cardList] = await Promise.all([
        getOwnerLoyaltyProgram().catch(() => null),
        getOwnerLoyaltyCards().catch(() => []),
      ]);
      if (prog) {
        setProgram(prog);
        setForm({
          requiredStamps: prog.requiredStamps ?? 10,
          rewardDescription: prog.rewardDescription ?? '',
          expirationDays: prog.expirationDays ?? '',
          noExpiration: !prog.expirationDays,
          active: prog.active ?? true,
        });
      }
      setCards(Array.isArray(cardList) ? cardList : []);
    } catch {
      showToast('Error al cargar datos de fidelidad', 'error');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { loadData(); }, [loadData]);

  const handleFieldChange = (e) => {
    const { name, value, type, checked } = e.target;
    setForm((prev) => ({ ...prev, [name]: type === 'checkbox' ? checked : value }));
  };

  const handleSave = async (e) => {
    e.preventDefault();
    if (!form.rewardDescription.trim()) {
      showToast('La descripción de la recompensa es obligatoria', 'error');
      return;
    }
    if (!form.requiredStamps || form.requiredStamps < 2) {
      showToast('Se necesitan al menos 2 sellos', 'error');
      return;
    }
    setSaving(true);
    try {
      const payload = {
        requiredStamps: parseInt(form.requiredStamps, 10),
        rewardDescription: form.rewardDescription.trim(),
        expirationDays: form.noExpiration ? null : (parseInt(form.expirationDays, 10) || null),
        active: form.active,
      };
      const saved = await upsertLoyaltyProgram(payload);
      setProgram(saved);
      showToast('Programa de fidelidad guardado', 'success');
    } catch {
      showToast('Error al guardar el programa', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleRedeem = async (card) => {
    const ok = await showConfirm(
      `¿Canjear la tarjeta de ${card.clientName ?? card.clientEmail ?? 'cliente'}? Esta acción no se puede deshacer.`
    );
    if (!ok) return;
    try {
      await redeemLoyaltyCard(card.id);
      showToast('Tarjeta canjeada correctamente', 'success');
      loadData();
    } catch {
      showToast('Error al canjear la tarjeta', 'error');
    }
  };

  const filteredCards = cards.filter((c) => {
    if (filter === 'active') return !c.completed;
    if (filter === 'completed') return c.completed && !c.redeemed;
    if (filter === 'redeemed') return c.redeemed;
    return true;
  });

  if (loading) {
    return (
      <div className="loyalty-management">
        <div className="loyalty-loading"><LoadingSpinner /></div>
      </div>
    );
  }

  return (
    <div className="loyalty-management">
      <div className="loyalty-header">
        <h2>Programa de Fidelidad</h2>
      </div>

      {/* Program config form */}
      <Card>
        <h3 className="loyalty-program-form__title">{program ? 'Configuración del programa' : 'Crear programa de sellos'}</h3>
        <p className="loyalty-filter-count" style={{ marginTop: 0 }}>
          Definí cuántos sellos necesita un cliente para ganar su recompensa.
        </p>
        <form className="loyalty-program-form" onSubmit={handleSave}>
          <div className="form-row">
            <div className="form-field">
              <label htmlFor="requiredStamps">Sellos necesarios</label>
              <input
                id="requiredStamps"
                name="requiredStamps"
                type="number"
                min="2"
                max="50"
                value={form.requiredStamps}
                onChange={handleFieldChange}
                required
              />
            </div>
          </div>

          <label htmlFor="rewardDescription">Descripción de la recompensa</label>
          <textarea
            id="rewardDescription"
            name="rewardDescription"
            rows={2}
            placeholder="Ej: Un servicio a elección gratis"
            value={form.rewardDescription}
            onChange={handleFieldChange}
            required
          />

          <div className="checkbox-row">
            <input
              id="noExpiration"
              name="noExpiration"
              type="checkbox"
              checked={form.noExpiration}
              onChange={handleFieldChange}
            />
            <label htmlFor="noExpiration" className="label-normal">
              Sin vencimiento del código de canje
            </label>
          </div>

          {!form.noExpiration && (
            <div className="form-field form-field--narrow">
              <label htmlFor="expirationDays">Días para canjear (desde que completa)</label>
              <input
                id="expirationDays"
                name="expirationDays"
                type="number"
                min="1"
                value={form.expirationDays}
                onChange={handleFieldChange}
                placeholder="ej: 30"
              />
            </div>
          )}

          <div className="checkbox-row">
            <input
              id="active"
              name="active"
              type="checkbox"
              checked={form.active}
              onChange={handleFieldChange}
            />
            <label htmlFor="active" className="label-normal">
              Programa activo (los clientes acumulan sellos)
            </label>
          </div>

          <div className="form-actions">
            <Button type="submit" variant="primary" disabled={saving}>
              {saving ? 'Guardando...' : program ? 'Guardar cambios' : 'Crear programa'}
            </Button>
          </div>
        </form>
      </Card>

      {/* Cards list */}
      <p className="loyalty-section-title">Tarjetas de clientes</p>

      <div className="loyalty-filter-row">
        <label htmlFor="card-filter" className="loyalty-filter-label">Filtrar:</label>
        <select id="card-filter" value={filter} onChange={(e) => setFilter(e.target.value)}>
          {FILTER_OPTIONS.map((o) => (
            <option key={o.value} value={o.value}>{o.label}</option>
          ))}
        </select>
        <span className="loyalty-filter-count">
          {filteredCards.length} tarjeta{filteredCards.length !== 1 ? 's' : ''}
        </span>
      </div>

      {filteredCards.length === 0 ? (
        <p className="loyalty-empty">No hay tarjetas que mostrar.</p>
      ) : (
        <div className="loyalty-cards-grid">
          {filteredCards.map((card) => (
            <div
              key={card.id}
              className={`loyalty-card-item${card.completed ? ' completed' : ''}${card.redeemed ? ' redeemed' : ''}`}
            >
              <div className="lc-header">
                <div>
                  <div className="lc-client">
                    {card.clientName ?? card.clientEmail ?? 'Cliente'}
                  </div>
                  {card.clientEmail && card.clientName && (
                    <div className="lc-company-email">{card.clientEmail}</div>
                  )}
                </div>
                <CardBadge card={card} />
              </div>

              <StampDots current={card.currentStamps} required={card.requiredStamps} />

              <div className="lc-progress">
                {card.currentStamps ?? 0} / {card.requiredStamps ?? '?'} sellos
              </div>

              {card.rewardDescription && (
                <div className="lc-reward">Premio: {card.rewardDescription}</div>
              )}

              {card.completed && card.redemptionCode && (
                <div>
                  <div className="lc-redeem-code-label">Código de canje:</div>
                  <div className="lc-redemption-code">{card.redemptionCode}</div>
                  {card.expiresAt && (
                    <div className="lc-expires">
                      Vence: {formatDate(card.expiresAt)}
                    </div>
                  )}
                </div>
              )}

              {card.completedAt && !card.redeemed && (
                <div className="lc-actions">
                  <Button
                    variant="success"
                    size="small"
                    onClick={() => handleRedeem(card)}
                  >
                    Marcar como canjeada
                  </Button>
                </div>
              )}

              {card.redeemedAt && (
                <div className="lc-redeem-date">
                  Canjeada el {formatDate(card.redeemedAt)}
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

export default LoyaltyManagement;
