import React, { useEffect, useState } from 'react';
import { useParams, useNavigate, Link } from 'react-router-dom';
import { useAuth } from '../state/AuthContext';
import { resolveFriendInviteToken, acceptFriendInviteToken } from '../services/api/friendsAPI';
import { showToast } from '../utils/showToast';
import { LoadingSpinnerBlock } from '../components/ui/LoadingSpinner';
import AuthLogo from '../components/auth/AuthLogo';
import { VINDA_PENDING_FRIEND_INVITE_KEY } from '../constants/friendInvite';
import './Auth.css';

/**
 * Landing pública /invite/:token — preview del invitador y CTA (login o aceptar).
 */
const InviteLandingPage = () => {
  const { token } = useParams();
  const navigate = useNavigate();
  const { isAuthenticated } = useAuth();
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [accepting, setAccepting] = useState(false);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      if (!token) {
        setData({ valid: false, reason: 'not_found' });
        setLoading(false);
        return;
      }
      setLoading(true);
      try {
        const res = await resolveFriendInviteToken(token);
        if (!cancelled) setData(res);
      } catch {
        if (!cancelled) setData({ valid: false, reason: 'not_found' });
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [token]);

  const goLogin = () => {
    if (token) sessionStorage.setItem(VINDA_PENDING_FRIEND_INVITE_KEY, token);
    navigate('/login');
  };

  const handleAccept = async () => {
    if (!token) return;
    setAccepting(true);
    try {
      await acceptFriendInviteToken(token);
      showToast('¡Listo! Ya son amigos en VINDA.', 'success');
      navigate('/client/friends');
    } catch (e) {
      showToast(e.message || 'No se pudo aceptar la invitación', 'error');
    } finally {
      setAccepting(false);
    }
  };

  if (loading) {
    return (
      <div className="auth-page">
        <div className="auth-card ilp-card-center">
          <LoadingSpinnerBlock size="md" minHeight="160px" />
        </div>
      </div>
    );
  }

  const invalid = !data?.valid;
  const reasonLabel =
    data?.reason === 'expired'
      ? 'Este enlace expiró.'
      : data?.reason === 'used'
        ? 'Este enlace ya fue usado.'
        : 'Invitación no encontrada.';

  return (
    <div className="auth-page">
      <div className="auth-card">
        <div className="auth-brand ilp-brand">
          <AuthLogo />
          <span className="auth-brand__wordmark">VINDA</span>
        </div>
        <h2 className="auth-title ilp-title-center">
          Invitación de amistad
        </h2>

        {invalid ? (
          <>
            <p className="auth-subtitle ilp-subtitle-center">
              {reasonLabel}
            </p>
            <div className="ilp-invalid-cta">
              <Link to="/login" className="auth-link">
                Ir al inicio de sesión
              </Link>
            </div>
          </>
        ) : (
          <>
            <p className="auth-subtitle ilp-subtitle-center">
              <strong>{data.creatorName || 'Alguien'}</strong> te invita a conectar en VINDA como amigo/a.
            </p>
            {!isAuthenticated ? (
              <div className="ilp-cta-wrap">
                <button type="button" onClick={goLogin} className="ilp-btn-primary">
                  Iniciar sesión para aceptar
                </button>
                <p className="ilp-footnote">
                  Si no tenés cuenta, registrate y volvé a abrir este enlace.
                </p>
              </div>
            ) : (
              <div className="ilp-accept-wrap">
                {accepting ? (
                  <LoadingSpinnerBlock minHeight="60px" />
                ) : (
                  <button type="button" onClick={handleAccept} className="ilp-btn-primary">
                    Agregar como amigo/a
                  </button>
                )}
              </div>
            )}
          </>
        )}
      </div>
    </div>
  );
};

export default InviteLandingPage;
