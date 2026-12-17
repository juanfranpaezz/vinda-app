import React, { useState, useEffect, useCallback } from 'react';
import Card from '../../components/ui/Card';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { getMyLoyaltyCards } from '../../services/api/loyaltyAPI';
import { formatDate } from '../../utils/dateUtils';
import './ClientLoyaltyPage.css';

const StampDots = ({ current, required }) => {
  const total = Math.max(required ?? 10, 1);
  const filled = Math.min(current ?? 0, total);
  return (
    <div className="cl-stamp-dots" aria-label={`${filled} de ${total} sellos`}>
      {Array.from({ length: total }).map((_, i) => (
        <span
          key={i}
          className={`cl-stamp-dot${i < filled ? ' filled' : ''}`}
          title={i < filled ? 'Sello completado' : 'Sello pendiente'}
        >
          {i < filled ? '' : ''}
        </span>
      ))}
    </div>
  );
};

const ClientLoyaltyPage = () => {
  const [cards, setCards] = useState([]);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await getMyLoyaltyCards();
      setCards(Array.isArray(data) ? data : []);
    } catch {
      showToast('Error al cargar tus tarjetas de fidelidad', 'error');
      setCards([]);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  if (loading) {
    return (
      <div className="client-loyalty-page">
        <div className="page-loading"><LoadingSpinner /></div>
      </div>
    );
  }

  return (
    <div className="client-loyalty-page">
      <div className="page-header">
        <h1>Mis tarjetas de fidelidad</h1>
        <p className="subtitle">
          Acumulá sellos por cada turno completado y ganá premios.
        </p>
      </div>

      {cards.length === 0 ? (
        <Card className="empty-state">
          <p>Todavía no tenés tarjetas de fidelidad.</p>
          <p className="cl-empty-hint">
            Reservá y asistí a turnos en empresas con programa de sellos para empezar a acumular.
          </p>
        </Card>
      ) : (
        <div className="cl-cards-grid">
          {cards.map((card) => (
            <Card key={card.id} className={`cl-loyalty-card${card.completed && !card.redeemed ? ' cl-card-completed' : ''}${card.redeemed ? ' cl-card-redeemed' : ''}`}>
              <div className="cl-card-header">
                <div className="cl-company-name">{card.companyName ?? 'Empresa'}</div>
                <div>
                  {card.redeemed && <span className="cl-badge badge-muted">Canjeada</span>}
                  {!card.redeemed && card.completed && <span className="cl-badge badge-success">Lista para canjear</span>}
                  {!card.completed && <span className="cl-badge badge-info">En progreso</span>}
                </div>
              </div>

              <StampDots current={card.currentStamps} required={card.requiredStamps} />

              <div className="cl-progress">
                <strong>{card.currentStamps ?? 0}</strong> / {card.requiredStamps ?? '?'} sellos
              </div>

              {card.rewardDescription && (
                <div className="cl-reward">
                  Premio: <em>{card.rewardDescription}</em>
                </div>
              )}

              {card.completed && card.redemptionCode && !card.redeemed && (
                <div className="cl-redemption-block">
                  <p className="cl-redemption-label">
                    Tu código de canje:
                  </p>
                  <div className="cl-redemption-code">{card.redemptionCode}</div>
                  <p className="cl-redemption-hint">
                    Presenta este código en la empresa para recibir tu premio.
                  </p>
                  {card.expiresAt && (
                    <p className="cl-redemption-expiry">
                      Vence: {formatDate(card.expiresAt)}
                    </p>
                  )}
                </div>
              )}

              {card.redeemed && card.redeemedAt && (
                <div className="cl-redeemed-date">
                  Canjeada el {formatDate(card.redeemedAt)}
                </div>
              )}
            </Card>
          ))}
        </div>
      )}
    </div>
  );
};

export default ClientLoyaltyPage;
