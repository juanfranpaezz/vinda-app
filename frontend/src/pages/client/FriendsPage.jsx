import React, { useEffect, useState, useCallback, useRef } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { UserPlus, Share2, Copy, Lock, Unlock, Shield, CalendarRange } from 'lucide-react';
import { useFriendsContext } from '../../state/FriendsContext';
import {
  sendFriendRequest,
  acceptFriendRequest,
  rejectFriendRequest,
  removeFriendship,
  blockFriend,
  updateFriendPrivacy,
  searchFriendUsers,
  generateFriendInviteLink,
} from '../../services/api/friendsAPI';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './FriendsPage.css';

const PRIVACY_OPTIONS = [
  { value: 'FREE_BUSY', label: 'Solo libre / ocupado', hint: 'Sin títulos ni detalles' },
  { value: 'PRIORITY_ONLY', label: 'Libre/ocupado + fijo o flexible', hint: 'Sin títulos' },
  { value: 'FULL', label: 'Ver detalles de eventos personales', hint: 'Títulos y notas (turnos negocio siguen genéricos)' },
];

const privacyIcon = (level) => {
  if (level === 'FULL') return <Unlock size={16} aria-hidden />;
  if (level === 'PRIORITY_ONLY') return <Shield size={16} aria-hidden />;
  return <Lock size={16} aria-hidden />;
};

const FriendsPage = () => {
  const { friends, incomingRequests, outgoingRequests, loading, refreshFriends } = useFriendsContext();
  const [searchParams] = useSearchParams();
  const tab = searchParams.get('tab') || '';

  const [searchQ, setSearchQ] = useState('');
  const [searchResults, setSearchResults] = useState([]);
  const [searching, setSearching] = useState(false);
  const searchTimer = useRef(null);

  const [inviteModal, setInviteModal] = useState(false);
  const [inviteData, setInviteData] = useState(null);
  const [inviteLoading, setInviteLoading] = useState(false);

  const [acceptModal, setAcceptModal] = useState(null);
  const [acceptPrivacy, setAcceptPrivacy] = useState('FREE_BUSY');

  const [privacyModal, setPrivacyModal] = useState(null);
  const [privacyChoice, setPrivacyChoice] = useState('FREE_BUSY');

  const [actionId, setActionId] = useState(null);

  useEffect(() => {
    refreshFriends();
  }, [refreshFriends]);

  useEffect(() => {
    if (tab === 'requests') {
      const el = document.getElementById('fr-incoming');
      el?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }, [tab]);

  const runSearch = useCallback(async (q) => {
    const t = q.trim();
    if (t.length < 2) {
      setSearchResults([]);
      return;
    }
    setSearching(true);
    try {
      const data = await searchFriendUsers(t);
      setSearchResults(Array.isArray(data) ? data : []);
    } catch (e) {
      logger.error('Error en búsqueda de amigos', e);
      setSearchResults([]);
      showToast(e.message || 'Error en la búsqueda', 'error');
    } finally {
      setSearching(false);
    }
  }, []);

  useEffect(() => {
    if (searchTimer.current) clearTimeout(searchTimer.current);
    searchTimer.current = setTimeout(() => {
      runSearch(searchQ);
    }, 400);
    return () => clearTimeout(searchTimer.current);
  }, [searchQ, runSearch]);

  const handleSendRequest = async (targetUserId) => {
    setActionId(`req-${targetUserId}`);
    try {
      await sendFriendRequest({ targetUserId });
      showToast('Solicitud enviada', 'success');
      await refreshFriends();
      runSearch(searchQ);
    } catch (e) {
      showToast(e.message || 'No se pudo enviar la solicitud', 'error');
    } finally {
      setActionId(null);
    }
  };

  const openAccept = (row) => {
    setAcceptPrivacy('FREE_BUSY');
    setAcceptModal(row);
  };

  const confirmAccept = async () => {
    if (!acceptModal) return;
    setActionId(`acc-${acceptModal.friendshipId}`);
    try {
      await acceptFriendRequest(acceptModal.friendshipId, { privacyLevel: acceptPrivacy });
      showToast('Solicitud aceptada', 'success');
      setAcceptModal(null);
      await refreshFriends();
    } catch (e) {
      showToast(e.message || 'Error al aceptar', 'error');
    } finally {
      setActionId(null);
    }
  };

  const handleReject = async (friendshipId) => {
    if (!(await showConfirm('¿Rechazar esta solicitud de amistad?', { title: 'Rechazar', confirmText: 'Rechazar' }))) return;
    setActionId(`rej-${friendshipId}`);
    try {
      await rejectFriendRequest(friendshipId);
      showToast('Solicitud rechazada', 'info');
      await refreshFriends();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    } finally {
      setActionId(null);
    }
  };

  const handleRemove = async (friendshipId, name) => {
    if (!(await showConfirm(`¿Eliminar a ${name} de tu lista de amigos?`, { title: 'Eliminar amistad', danger: true, confirmText: 'Eliminar' }))) return;
    setActionId(`rm-${friendshipId}`);
    try {
      await removeFriendship(friendshipId);
      showToast('Amistad eliminada', 'success');
      await refreshFriends();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    } finally {
      setActionId(null);
    }
  };

  const handleBlock = async (friendshipId, name) => {
    if (!(await showConfirm(`¿Bloquear a ${name}? No podrán enviarte solicitudes.`, { title: 'Bloquear', danger: true, confirmText: 'Bloquear' }))) return;
    setActionId(`blk-${friendshipId}`);
    try {
      await blockFriend(friendshipId);
      showToast('Usuario bloqueado', 'success');
      await refreshFriends();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    } finally {
      setActionId(null);
    }
  };

  const openPrivacy = (f) => {
    setPrivacyChoice(f.myPrivacyLevel || 'FREE_BUSY');
    setPrivacyModal(f);
  };

  const savePrivacy = async () => {
    if (!privacyModal) return;
    setActionId(`pr-${privacyModal.friendshipId}`);
    try {
      await updateFriendPrivacy(privacyModal.friendshipId, { privacyLevel: privacyChoice });
      showToast('Privacidad actualizada', 'success');
      setPrivacyModal(null);
      await refreshFriends();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    } finally {
      setActionId(null);
    }
  };

  const openInvite = async () => {
    setInviteModal(true);
    setInviteData(null);
    setInviteLoading(true);
    try {
      const data = await generateFriendInviteLink();
      setInviteData(data);
    } catch (e) {
      showToast(e.message || 'No se pudo generar el enlace', 'error');
      setInviteModal(false);
    } finally {
      setInviteLoading(false);
    }
  };

  const copyInvite = async () => {
    if (!inviteData?.url) return;
    try {
      await navigator.clipboard.writeText(inviteData.url);
      showToast('Link copiado', 'success');
    } catch {
      showToast('No se pudo copiar', 'error');
    }
  };

  const shareWhatsApp = () => {
    if (!inviteData?.url) return;
    const text = encodeURIComponent(`Sumate como amigo/a en VINDA: ${inviteData.url}`);
    window.open(`https://wa.me/?text=${text}`, '_blank', 'noopener,noreferrer');
  };

  if (loading && friends.length === 0 && incomingRequests.length === 0) {
    return (
      <div className="fr-page">
        <LoadingSpinnerBlock minHeight="240px" />
      </div>
    );
  }

  return (
    <div className="fr-page">
      <header className="fr-header">
        <div>
          <h1 className="fr-title">Mis amigos</h1>
          <p className="fr-subtitle">Buscá personas, gestioná solicitudes y compartí tu invitación.</p>
        </div>
        <div className="fr-header-actions">
          <Link to="/client/coordination" className="fr-btn fr-btn--ghost fr-header-link">
            <CalendarRange size={18} aria-hidden /> Buscar hueco
          </Link>
          <button type="button" className="fr-btn fr-btn--primary" onClick={openInvite}>
            <UserPlus size={18} /> Invitar
          </button>
        </div>
      </header>

      <div className="fr-search">
        <input
          type="search"
          placeholder="Buscar por nombre o email (mín. 2 caracteres)…"
          value={searchQ}
          onChange={(e) => setSearchQ(e.target.value)}
          aria-label="Buscar usuarios"
        />
        {(searching || searchResults.length > 0) && (
          <div className="fr-search-results">
            {searching && <div className="fr-search-row">Buscando…</div>}
            {!searching &&
              searchResults.map((u) => (
                <div key={u.userId} className="fr-search-row">
                  <div>
                    <strong>{u.fullName || 'Usuario'}</strong>
                    <div className="fr-card-meta">
                      {u.isFriend ? 'Ya es tu amigo' : u.hasPendingRequest ? 'Solicitud pendiente' : ''}
                    </div>
                  </div>
                  {!u.isFriend && !u.hasPendingRequest && (
                    <button
                      type="button"
                      className="fr-btn fr-btn--ghost"
                      disabled={actionId === `req-${u.userId}`}
                      onClick={() => handleSendRequest(u.userId)}
                    >
                      Agregar
                    </button>
                  )}
                </div>
              ))}
          </div>
        )}
      </div>

      <section className="fr-section" id="fr-incoming">
        <h2 className="fr-section-title">
          Solicitudes pendientes
          {incomingRequests.length > 0 && (
            <span className="fr-badge fr-badge--ml">
              {incomingRequests.length}
            </span>
          )}
        </h2>
        {incomingRequests.length === 0 ? (
          <p className="fr-empty">No tenés solicitudes entrantes.</p>
        ) : (
          incomingRequests.map((r) => (
            <div key={r.friendshipId} className="fr-card">
              <div>
                <strong>{r.otherUserName}</strong>
                <div className="fr-card-meta">{r.otherUserEmail}</div>
              </div>
              <div className="fr-card-actions">
                <button type="button" className="fr-btn fr-btn--primary" onClick={() => openAccept(r)}>
                  Aceptar
                </button>
                <button type="button" className="fr-btn fr-btn--ghost" onClick={() => handleReject(r.friendshipId)}>
                  Rechazar
                </button>
              </div>
            </div>
          ))
        )}
      </section>

      <section className="fr-section">
        <h2 className="fr-section-title">Mis amigos</h2>
        {friends.length === 0 ? (
          <p className="fr-empty">Todavía no tenés amigos agregados.</p>
        ) : (
          friends.map((f) => (
            <div key={f.friendshipId} className="fr-card">
              <div>
                <strong>{f.friendName}</strong>
                <div className="fr-card-meta">{f.friendEmail}</div>
              </div>
              <div className="fr-card-actions">
                <button
                  type="button"
                  className="fr-btn fr-btn--ghost"
                  title="Nivel de privacidad que vos mostrás"
                  onClick={() => openPrivacy(f)}
                >
                  {privacyIcon(f.myPrivacyLevel)} Privacidad
                </button>
                <button
                  type="button"
                  className="fr-btn fr-btn--ghost"
                  disabled={actionId === `rm-${f.friendshipId}`}
                  onClick={() => handleRemove(f.friendshipId, f.friendName)}
                >
                  Quitar
                </button>
                <button
                  type="button"
                  className="fr-btn fr-btn--danger"
                  disabled={actionId === `blk-${f.friendshipId}`}
                  onClick={() => handleBlock(f.friendshipId, f.friendName)}
                >
                  Bloquear
                </button>
              </div>
            </div>
          ))
        )}
      </section>

      <section className="fr-section">
        <h2 className="fr-section-title">Solicitudes enviadas</h2>
        {outgoingRequests.length === 0 ? (
          <p className="fr-empty">No tenés solicitudes enviadas pendientes.</p>
        ) : (
          outgoingRequests.map((r) => (
            <div key={r.friendshipId} className="fr-card">
              <div>
                <strong>{r.otherUserName}</strong>
                <div className="fr-card-meta">Esperando respuesta · {r.otherUserEmail}</div>
              </div>
            </div>
          ))
        )}
      </section>

      {inviteModal && (
        <div className="fr-modal-overlay" role="dialog" aria-modal="true" aria-labelledby="fr-inv-title">
          <div className="fr-modal">
            <h3 id="fr-inv-title">Invitar por link</h3>
            {inviteLoading && <LoadingSpinnerBlock minHeight="80px" />}
            {!inviteLoading && inviteData && (
              <>
                <p className="fr-modal-text">
                  Compartí este enlace por WhatsApp o donde quieras. Quien lo use se sumará como amigo/a (enlace de un solo uso).
                </p>
                <div className="fr-link-copy">{inviteData.url}</div>
                <div className="fr-modal-actions">
                  <button type="button" className="fr-btn fr-btn--ghost" onClick={copyInvite}>
                    <Copy size={16} /> Copiar
                  </button>
                  <button type="button" className="fr-btn fr-btn--primary" onClick={shareWhatsApp}>
                    <Share2 size={16} /> WhatsApp
                  </button>
                  <button type="button" className="fr-btn fr-btn--ghost" onClick={() => setInviteModal(false)}>
                    Cerrar
                  </button>
                </div>
              </>
            )}
          </div>
        </div>
      )}

      {acceptModal && (
        <div className="fr-modal-overlay" role="dialog" aria-modal="true">
          <div className="fr-modal">
            <h3>Aceptar solicitud</h3>
            <p className="fr-modal-text--plain">Elegí qué compartir con {acceptModal.otherUserName}:</p>
            <div className="fr-radio-group">
              {PRIVACY_OPTIONS.map((o) => (
                <label key={o.value}>
                  <input
                    type="radio"
                    name="accPriv"
                    value={o.value}
                    checked={acceptPrivacy === o.value}
                    onChange={() => setAcceptPrivacy(o.value)}
                  />
                  <span>
                    <strong>{o.label}</strong>
                    <div className="fr-card-meta">{o.hint}</div>
                  </span>
                </label>
              ))}
            </div>
            <div className="fr-modal-actions">
              <button type="button" className="fr-btn fr-btn--ghost" onClick={() => setAcceptModal(null)}>
                Cancelar
              </button>
              <button
                type="button"
                className="fr-btn fr-btn--primary"
                disabled={actionId === `acc-${acceptModal.friendshipId}`}
                onClick={confirmAccept}
              >
                Aceptar
              </button>
            </div>
          </div>
        </div>
      )}

      {privacyModal && (
        <div className="fr-modal-overlay" role="dialog" aria-modal="true">
          <div className="fr-modal">
            <h3>Mi privacidad con {privacyModal.friendName}</h3>
            <p className="fr-card-meta">Lo que vos mostrás a esta persona en tu calendario compartido.</p>
            <div className="fr-radio-group">
              {PRIVACY_OPTIONS.map((o) => (
                <label key={o.value}>
                  <input
                    type="radio"
                    name="priv"
                    value={o.value}
                    checked={privacyChoice === o.value}
                    onChange={() => setPrivacyChoice(o.value)}
                  />
                  <span>
                    <strong>{o.label}</strong>
                    <div className="fr-card-meta">{o.hint}</div>
                  </span>
                </label>
              ))}
            </div>
            <div className="fr-modal-actions">
              <button type="button" className="fr-btn fr-btn--ghost" onClick={() => setPrivacyModal(null)}>
                Cancelar
              </button>
              <button
                type="button"
                className="fr-btn fr-btn--primary"
                disabled={actionId === `pr-${privacyModal.friendshipId}`}
                onClick={savePrivacy}
              >
                Guardar
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default FriendsPage;
