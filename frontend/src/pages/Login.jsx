import React, { useState, useCallback, useEffect } from 'react';
import { useNavigate, useLocation, Link } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { yupResolver } from '@hookform/resolvers/yup';
import { AlertCircle } from 'lucide-react';
import { useAuth } from '../state/AuthContext';
import Input from '../components/ui/Input';
import LoadingButton from '../components/ui/LoadingButton';
import { showToast } from '../utils/showToast';
import { loginSchema } from '../utils/validationSchemas';
import { processEmailForBackend } from '../utils/emailHelper';
import AuthLogo from '../components/auth/AuthLogo';
import GoogleSignInButton from '../components/auth/GoogleSignInButton';
import { acceptFriendInviteToken } from '../services/api/friendsAPI';
import { VINDA_PENDING_FRIEND_INVITE_KEY } from '../constants/friendInvite';
import './Auth.css';

const Login = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { loginUnified, loginWithGoogle, isAuthenticated, loading: authLoading, currentRole, getRoleHomePath, isAdmin } = useAuth();
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const [googleLoading, setGoogleLoading] = useState(false);
  // Holds the processed email outside of form submit scope so catch block can access it
  const lastProcessedEmail = React.useRef('');
  // Tracks whether a navigation was already initiated (pendingInvite or returnUrl path in onSubmit)
  // to prevent the post-submit useEffect from firing a duplicate navigate. (R-46 double-nav guard)
  const navigatedRef = React.useRef(false);

  // Guard via useEffect: navega cuando isAuthenticated flushea y NO hay submit en curso.
  // useEffect garantiza que currentRole/isOwner/etc. ya están seteados tras el batch de setState
  // de loadUserRoles — evita que ProtectedRoute rebote por state pendiente de flush.
  // loading=true → submit en curso, onSubmit maneja pendingInvite/returnUrl; defer al effect.
  // googleLoading=true → Google flow maneja su propio navigate(); effect no dispara.
  // authLoading=true → init inicial corriendo, no redirigir (evita parpadeo en page refresh).
  // navigatedRef=true → onSubmit ya navegó (pendingInvite/returnUrl); effect no duplica.
  // Este effect es el fix central del bug "tengo que apretar 2 veces": el primer click setea
  // isAuthenticated=true, loading pasa a false en el finally, el effect se dispara con state
  // completo y navega correctamente al home del rol. (R-46)
  useEffect(() => {
    if (authLoading || !isAuthenticated || loading || googleLoading) return;
    if (navigatedRef.current) return;
    navigatedRef.current = true;
    const params = new URLSearchParams(location.search);
    const returnUrl = params.get('returnUrl');
    const isValidReturnUrl = (url) =>
      typeof url === 'string' &&
      /^\/[^/\\]/.test(url) &&
      !url.includes('\n') &&
      !url.includes('\r');
    if (returnUrl && isValidReturnUrl(returnUrl)) {
      navigate(returnUrl, { replace: true });
      return;
    }
    // [invariante] admin redirect usa isAdmin (derivado de JWT claim 'accountRole') — NO currentRole.
    // currentRole es el rol de empresa (OWNER/PROFESSIONAL) y es null para ADMIN (sin companies).
    // Sin este guard, el fallback '/client/agenda' lleva al admin al panel de clientes. (BUG-ADMIN-REDIRECT)
    if (isAdmin) {
      navigate('/admin', { replace: true });
      return;
    }
    const homePath = (currentRole && getRoleHomePath) ? getRoleHomePath(currentRole) : '/client/agenda';
    navigate(homePath !== '/' ? homePath : '/client/agenda', { replace: true });
  }, [isAuthenticated, authLoading, loading, googleLoading, currentRole, getRoleHomePath, isAdmin, navigate, location.search]);

  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm({
    resolver: yupResolver(loginSchema),
    mode: 'onBlur', // Validate on blur for better UX
    defaultValues: {
      email: '',
      password: '',
    },
  });

  const handleGoogleSuccess = useCallback(async (credential) => {
    setError('');
    setGoogleLoading(true);
    try {
      const result = await loginWithGoogle(credential);
      showToast('Bienvenido', 'success');

      // Marcar si el usuario no tiene teléfono para mostrar el banner
      if (result?.hasPhone === false) {
        sessionStorage.setItem('vinda_show_phone_banner', '1');
      }

      await new Promise(resolve => setTimeout(resolve, 100));

      const pendingInvite = sessionStorage.getItem(VINDA_PENDING_FRIEND_INVITE_KEY);
      if (pendingInvite) {
        sessionStorage.removeItem(VINDA_PENDING_FRIEND_INVITE_KEY);
        navigatedRef.current = true; // Prevent useEffect from double-navigating after googleLoading→false
        try {
          await acceptFriendInviteToken(pendingInvite);
          showToast('Invitación de amistad aceptada', 'success');
          navigate('/client/friends');
          return;
        } catch {
          navigate('/client/friends');
          return;
        }
      }

      const params = new URLSearchParams(location.search);
      const returnUrl = params.get('returnUrl');
      // REVIEW-9: Stricter validation to prevent encoded bypasses (%2F%2F, %0A newlines, etc.)
      const isValidReturnUrl = (url) =>
        typeof url === 'string' &&
        /^\/[^/\\]/.test(url) &&        // starts with / but not // or /\
        !url.includes('\n') &&           // no newlines
        !url.includes('\r');             // no carriage returns

      if (returnUrl && isValidReturnUrl(returnUrl)) {
        navigatedRef.current = true;
        navigate(returnUrl);
        return;
      }

      navigatedRef.current = true; // Mark before navigate; useEffect guard checks this after googleLoading→false
      const redirectPath = result?.redirectPath || '/client/agenda';
      navigate(redirectPath);
    } catch (err) {
      const msg = err.message && /[áéíóúñ]/i.test(err.message)
        ? err.message
        : 'No se pudo iniciar sesión con Google. Intentá de nuevo.';
      setError(msg);
      showToast(msg, 'error');
    } finally {
      setGoogleLoading(false);
    }
  }, [loginWithGoogle, navigate, location.search]);

  const handleGoogleError = useCallback((err) => {
    console.error('[Login] Google OAuth error:', err);
    showToast('No se pudo conectar con Google. Intentá de nuevo.', 'error');
  }, []);

  const onSubmit = async (data) => {
    setError('');

    try {
      setLoading(true);
      
      const processedEmail = processEmailForBackend(data.email);
      lastProcessedEmail.current = processedEmail;

      // redirectPath from loginUnified is intentionally unused: role-based redirect
      // is handled by the useEffect guard after loading resets to false (avoids ProtectedRoute
      // bounce from unflushed setState). returnUrl and pendingInvite still use navigate+return below.
      await loginUnified(processedEmail, data.password);

      showToast('Bienvenido', 'success');

      await new Promise((resolve) => setTimeout(resolve, 100));

      const pendingInvite = sessionStorage.getItem(VINDA_PENDING_FRIEND_INVITE_KEY);
      if (pendingInvite) {
        sessionStorage.removeItem(VINDA_PENDING_FRIEND_INVITE_KEY);
        navigatedRef.current = true; // Mark navigated so useEffect does not fire a duplicate
        try {
          await acceptFriendInviteToken(pendingInvite);
          showToast('Invitación de amistad aceptada', 'success');
          navigate('/client/friends');
          return;
        } catch (inviteErr) {
          showToast(inviteErr.message || 'No se pudo completar la invitación. Revisá Amigos.', 'error');
          navigate('/client/friends');
          return;
        }
      }

      // returnUrl takes priority — navigate explicitly and mark navigatedRef so the useEffect guard
      // does not fire a second navigate once loading resets to false. (REVIEW-9: bypass protection)
      const params = new URLSearchParams(location.search);
      const returnUrl = params.get('returnUrl');
      const isValidReturnUrl = (url) =>
        typeof url === 'string' &&
        /^\/[^/\\]/.test(url) &&        // starts with / but not // or /\
        !url.includes('\n') &&           // no newlines
        !url.includes('\r');             // no carriage returns

      if (returnUrl && isValidReturnUrl(returnUrl)) {
        navigatedRef.current = true; // Mark navigated so useEffect does not duplicate
        navigate(returnUrl);
        return;
      }

      // Role-based redirect is handled by the useEffect guard that fires after loading → false.
      // This avoids the race where navigate() runs before React flushes the setState calls inside
      // loadUserRoles(), which caused ProtectedRoute to bounce the user (double-click bug). (R-46)

    } catch (error) {
      // Caso: email sin verificar — backend emite 401 con body { error: "EMAIL_NOT_VERIFIED" }
      // (A-01: uniformado a 401 para evitar oracle de credenciales; el body preserva el code)
      // 2026-05-17 fix: redirect a /verify-email?email=X (flow código 6 dígitos commit ec6ab2fa).
      // ANTES renderizábamos un bloque inline con copy viejo ("hacé clic en el enlace") que
      // ya NO existe — el backend ahora manda código 6d, no link. /verify-email tiene el input
      // de 6 cajitas con paste auto, cooldown, anti-phishing. NO duplicar acá. (R-46)
      if (
        error.message === 'EMAIL_NOT_VERIFIED' ||
        error.data?.error === 'EMAIL_NOT_VERIFIED' ||
        (error.status === 401 && error.data?.error === 'EMAIL_NOT_VERIFIED')
      ) {
        // Preservar returnUrl actual para que post-verify+login vuelva a destino original.
        const params = new URLSearchParams(location.search);
        const returnUrl = params.get('returnUrl');
        if (returnUrl) {
          // VerifyEmail.jsx lee sessionStorage 'vinda_post_verify_returnUrl' al success.
          sessionStorage.setItem('vinda_post_verify_returnUrl', returnUrl);
        }
        showToast('Tu cuenta aún no fue verificada. Ingresá el código que te enviamos por email.', 'info');
        navigatedRef.current = true; // El useEffect guard no debe duplicar el navigate.
        navigate(`/verify-email?email=${encodeURIComponent(lastProcessedEmail.current)}`);
        return;
      }

      // Caso: error de red / servidor no disponible
      if (error.isNetworkError || !error.status) {
        const msg = 'No pudimos conectar con el servidor. Revisá tu conexión e intentá de nuevo.';
        setError(msg);
        showToast(msg, 'error');
        return;
      }

      // Caso: cuenta deshabilitada
      if (
        error.message?.toLowerCase().includes('desactivada') ||
        error.message?.toLowerCase().includes('deshabilitada')
      ) {
        const msg = 'Tu cuenta está deshabilitada. Contactanos para más información.';
        setError(msg);
        showToast(msg, 'error');
        return;
      }

      // Caso: credenciales incorrectas (401) o no encontrado (404)
      if (error.status === 401 || error.status === 404) {
        const msg = 'Email o contraseña incorrectos.';
        setError(msg);
        showToast(msg, 'error');
        return;
      }

      // Caso: error 500 u otros genéricos
      if (error.status >= 500) {
        const msg = 'Ocurrió un error inesperado. Intentá de nuevo en unos minutos.';
        setError(msg);
        showToast(msg, 'error');
        return;
      }

      // Fallback: usar mensaje del backend si existe y está en español, sino genérico
      const msg = error.message && /[áéíóúñ]/i.test(error.message)
        ? error.message
        : 'Email o contraseña incorrectos.';
      setError(msg);
      showToast(msg, 'error');
    } finally {
      setLoading(false);
    }
  };

  // 2026-05-17: handleResendVerification + bloque "emailNotVerified" inline ELIMINADOS.
  // El flow nuevo (commit ec6ab2fa, código 6 dígitos) NO renderiza el reenvío inline en /login —
  // redirige a /verify-email?email=X donde existe el input de 6 cajitas + cooldown + paste auto +
  // anti-phishing reminder. authAPI import también removido del top porque ya no se usa acá.

  return (
    <div className="auth-page">
      <div className="auth-card">
        <div className="login-back-link-wrap">
          <Link to="/" className="login-back-link">
            Volver al inicio
          </Link>
        </div>
        <div className="auth-brand">
          <AuthLogo />
          <span className="auth-brand__wordmark">VINDA</span>
        </div>
        <h2 className="auth-title">Iniciar sesión</h2>
        <p className="auth-subtitle">
          El sistema detecta automáticamente si sos profesional o cliente.
        </p>
        {/* [UX-LOCK] Google OAuth ANTES del form — prioridad visual por Fogg Behavior Model (Ability). Ver PO_GOOGLE_OAUTH_2026-04-06.md */}
        <GoogleSignInButton
          onSuccess={handleGoogleSuccess}
          onError={handleGoogleError}
          loading={googleLoading || loading}
        />
        <div className="auth-divider" aria-hidden>
          <span>o</span>
        </div>
        <form
          className="auth-form"
          onSubmit={handleSubmit(onSubmit)}
          data-testid="login-form"
        >
          {error && (
            <div className="auth-error" role="alert">
              <AlertCircle size={18} aria-hidden />
              <span>{error}</span>
            </div>
          )}
          {/* R-A11Y-01: name prop explicit so Input.jsx id={name} generates "email"/"password"
              instead of "undefined" — label htmlFor association was broken without it (LG-01/LG-02) */}
          <Input
            label="Email"
            type="text"
            name="email"
            placeholder="tu@email.com"
            data-testid="login-email"
            {...register('email')}
            error={errors.email?.message}
          />
          <Input
            label="Contraseña"
            type="password"
            name="password"
            data-testid="login-password"
            {...register('password')}
            error={errors.password?.message}
          />
          <div className="auth-forgot-wrap">
            <Link to="/forgot-password" className="auth-link auth-link--small">
              Olvidé mi contraseña
            </Link>
          </div>
          <div className="auth-submit-wrap">
            <LoadingButton type="submit" loading={loading} data-testid="login-submit">
              Iniciar sesión
            </LoadingButton>
          </div>
          <div className="auth-footer">
            <p>
              ¿No tenés cuenta?{' '}
              <Link to="/register" className="auth-link">
                Regístrate aquí
              </Link>
            </p>
          </div>
        </form>
      </div>
    </div>
  );
};

export default Login;
