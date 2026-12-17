import React, { useState, useEffect } from 'react';
import { getBlockStatus, requestUnblock } from '../../services/api/clientBlockAPI';
import { showToast } from '../../utils/showToast';
import Button from '../ui/Button';
import './BlockedClientBanner.css';

/**
 * Muestra aviso de bloqueo y formulario de solicitud de desbloqueo cuando el cliente está bloqueado en la empresa.
 * Usar en páginas donde se muestre una empresa (ej. CompanyPublicProfile, BookingLandingPage) con companyId en contexto.
 */
const BlockedClientBanner = ({ companyId, companyName = 'este establecimiento' }) => {
  const [block, setBlock] = useState(null);
  const [loading, setLoading] = useState(true);
  const [message, setMessage] = useState('');
  const [sending, setSending] = useState(false);

  useEffect(() => {
    if (!companyId) {
      setLoading(false);
      return;
    }
    let cancelled = false;
    getBlockStatus(Number(companyId))
      .then((data) => {
        if (!cancelled && data && data.id) setBlock(data);
      })
      .catch(() => { if (!cancelled) setBlock(null); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [companyId]);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!companyId) return;
    setSending(true);
    try {
      await requestUnblock(Number(companyId), { message: message.trim() || undefined });
      showToast('Solicitud enviada. El establecimiento te responderá cuando la revise.', 'success');
      setBlock((prev) => prev ? { ...prev, unblockRequestedAt: new Date().toISOString(), unblockMessage: message.trim() } : null);
      setMessage('');
    } catch (err) {
      showToast(err?.response?.data?.message || 'No se pudo enviar la solicitud', 'error');
    } finally {
      setSending(false);
    }
  };

  if (loading || !block) return null;

  const alreadyRequested = !!block.unblockRequestedAt;

  return (
    <div className="bcb-banner">
      <p className="bcb-title">
        Tu cuenta está bloqueada en {companyName}.
      </p>
      <p className="bcb-msg">
        No podés reservar turnos, inscribirte en lista de espera ni enviar mensajes hasta que el establecimiento te desbloquee.
      </p>
      {alreadyRequested ? (
        <p className="bcb-already">
          Ya enviaste una solicitud de desbloqueo. Cuando el establecimiento la revise te responderá.
        </p>
      ) : (
        <form onSubmit={handleSubmit} className="bcb-form">
          <textarea
            placeholder="Opcional: escribí un mensaje para solicitar el desbloqueo..."
            value={message}
            onChange={(e) => setMessage(e.target.value)}
            maxLength={2000}
            rows={2}
            className="bcb-textarea"
          />
          <Button type="submit" disabled={sending}>
            {sending ? 'Enviando…' : 'Enviar solicitud de desbloqueo'}
          </Button>
        </form>
      )}
    </div>
  );
};

export default BlockedClientBanner;
