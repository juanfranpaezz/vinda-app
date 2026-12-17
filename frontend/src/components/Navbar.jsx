import React, { useState, useEffect, useCallback, useRef } from 'react';
import { Link, useNavigate, useLocation } from 'react-router-dom';
import { Calendar, Search, LayoutGrid, HelpCircle, Shield, Users, CalendarRange, ChevronDown, User, LogOut, Star, Sun, Moon, Building2, UserCheck } from 'lucide-react';
import { useAuth } from '../state/AuthContext';
import { useNavContextMode, businessHomePath } from '../hooks/useNavContextMode';
import { useFamilyContext } from '../state/FamilyContext';
import UserMenu from './UserMenu';
import NotificationBell from './NotificationBell';
import FamilyCalendarSwitcher from './FamilyCalendarSwitcher';
import { getClientUnreadCount } from '../services/api/chatAPI';
import { checkFeedbackEligibility } from '../services/api/ratingAPI';
import OwnerSubheader from './subheaders/OwnerSubheader';
import SupervisorSubheader from './subheaders/SupervisorSubheader';
import ProfessionalSubheader from './subheaders/ProfessionalSubheader';
import VindaOrbitLoaderV3 from './VindaOrbitLoaderV3';
import { toggleTheme, getTheme } from '../utils/theme';
import { getLogoColor } from '../utils/logoColor';
// NEW-03 W-B10b: privacy-mode crash protection — safe wrappers for incognito/strict-storage browsers
import { safeGetItem, safeSetItem } from '../utils/safeLocalStorage';
import './Navbar.css';

/** Preset "VINDA LOGO" (CEO decision 2026-04-08) — size=40 for navbar
 *  [UX-LOCK] Logo color adapts to theme: navy on light, light on dark. Fixed 2026-04-08.
 *  Color is set dynamically in the component based on current theme.
 */
const NAVBAR_LOGO_CONFIG_BASE = {
  size: 40,
  speed: 2.4,
  strokeV: 36,
  strokeOrbit: 36,
  vAngle: 60,
  dotRadius: 33,
  orbitYOffset: -70,
  orbitScale: 0.96,
  easingMode: 'linear',
  outlineEnabled: true,
  outlineVWidth: 18,
  outlineOrbitWidth: 18,
  backgroundColor: 'transparent',
  dotVisible: false,
  floatEnabled: false,
};

/**
 * Barra de navegación principal del sistema.
 * 
 * Header principal (todos excepto administrador):
 * - Mis turnos
 * - Sacar un turno
 * - Ver mi perfil
 * - Cerrar sesión
 * 
 * §28 PO — Modo Personal / Mi negocio: conmutador explícito; en Personal se muestran
 * enlaces de cliente (turnos, calendario, buscar, novedades, amigos, coordinación).
 * En Mi negocio se muestra el subheader operativo (owner / supervisor / profesional).
 */
const Navbar = () => {
  const { isAuthenticated, isProfessional, isOwner, isSupervisor, user, currentCompany, currentRole, logout } = useAuth();
  const { familyMembers } = useFamilyContext();
  const location = useLocation();
  const navigate = useNavigate();
  const canBusinessMode = isOwner || isSupervisor || isProfessional;
  const { navMode, setNavMode } = useNavContextMode(canBusinessMode, location.pathname);

  const [familyTipDismissed, setFamilyTipDismissed] = useState(
    () => typeof window !== 'undefined' && safeGetItem('vinda_dismiss_family_tip') === '1'
  );
  const [masOpen, setMasOpen] = useState(false);
  const [masDropUp, setMasDropUp] = useState(false);
  const [feedbackEligible, setFeedbackEligible] = useState(false);
  const [currentTheme, setCurrentTheme] = useState(() =>
    typeof window !== 'undefined' ? getTheme() : 'dark'
  );
  const masRef = useRef(null);
  const masButtonRef = useRef(null);

  const handleThemeToggle = useCallback(() => {
    const next = toggleTheme();
    setCurrentTheme(next);
  }, []);

  // Logo color adapts to theme: navy on light, near-white on dark
  const NAVBAR_LOGO_CONFIG = {
    ...NAVBAR_LOGO_CONFIG_BASE,
    color: getLogoColor(currentTheme),
  };

  // Verificar elegibilidad para feedback al abrir el menú
  useEffect(() => {
    if (!isAuthenticated) return;
    checkFeedbackEligibility()
      .then((res) => setFeedbackEligible(res?.eligible ?? false))
      .catch(() => {});
  }, [isAuthenticated]);

  // Cerrar dropdown "Más" al hacer click fuera
  useEffect(() => {
    const handler = (e) => {
      if (masRef.current && !masRef.current.contains(e.target)) {
        setMasOpen(false);
      }
    };
    document.addEventListener('mousedown', handler);
    return () => document.removeEventListener('mousedown', handler);
  }, []);

  const handleLogout = useCallback(async () => {
    setMasOpen(false);
    await logout();
    navigate('/login');
  }, [logout, navigate]);

  //  FIX: No ocultar navbar durante carga si hay sesión almacenada
  // Esto previene parpadeo durante navegación
  const hasStoredSession = typeof window !== 'undefined' &&
    safeGetItem('vinda_token') &&
    safeGetItem('vinda_user');
  
  // Si no está autenticado y no hay sesión almacenada, mostrar navbar pública mínima
  // con CTA de registro de consumidor (F7-H1). Solo el logo + "Soy cliente" — no exponer
  // rutas internas a visitantes no autenticados (R-46: visibilidad condicional por auth state).
  if (!isAuthenticated && !hasStoredSession) {
    return (
      <nav className="navbar-public" aria-label="Navegación principal">
        <div className="navbar-public__inner">
          <Link to="/" className="navbar-logo" aria-label="VINDA — Inicio">
            <VindaOrbitLoaderV3 {...NAVBAR_LOGO_CONFIG} />
          </Link>
          {/* [UX-LOCK] CTA "Soy cliente" — label corto maximiza conversión; solo visible
              para usuarios no autenticados. Evitar mostrar si hay sesión para no confundir
              usuarios ya registrados. Decisión PO F7-H1 2026-04-21. */}
          <Link
            to="/consumer/register"
            className="navbar-cta-link"
            aria-label="Registrarte como cliente"
          >
            <UserCheck size={17} aria-hidden="true" />
            Soy cliente
          </Link>
        </div>
      </nav>
    );
  }

  // Barra mínima para administrador plataforma
  if (user?.role === 'ADMINISTRATOR') {
    return (
      <nav className="navbar-admin">
        <div className="navbar-admin__inner">
          <VindaOrbitLoaderV3 {...NAVBAR_LOGO_CONFIG} aria-label="VINDA" />
          <div className="navbar-admin__links">
            <Link to="/admin" className="navbar-admin__link">
              <Shield size={18} /> Admin
            </Link>
            <Link to="/ayuda" className="navbar-admin__link">
              <HelpCircle size={18} /> Ayuda
            </Link>
            <UserMenu />
          </div>
        </div>
      </nav>
    );
  }

  // linkStyle/masItemStyle/subheaderLinkStyle removed — now handled via CSS classes

  // Prioridad: currentRole > OWNER > SUPERVISOR > PROFESSIONAL
  const effectiveRole = currentRole || (isOwner ? 'OWNER' : isSupervisor ? 'SUPERVISOR' : isProfessional ? 'PROFESSIONAL' : null);

  const scheduleOnlyPro =
    canBusinessMode &&
    navMode === 'business' &&
    effectiveRole === 'PROFESSIONAL' &&
    currentCompany?.role === 'PROFESSIONAL' &&
    currentCompany?.scheduleOnly === true;

  const showBusinessSubheader = canBusinessMode && navMode === 'business' && effectiveRole;

  const logoTo =
    navMode === 'personal' || !effectiveRole
      ? '/client/agenda'
      : businessHomePath(effectiveRole);

  //  FIX: Forzar actualización cuando cambien los roles del usuario
  // Crear una key única basada en los roles para garantizar re-render
  const rolesKey = React.useMemo(() => {
    return `${isOwner}-${isSupervisor}-${isProfessional}-${currentRole}-${currentCompany?.companyId || 'none'}-${navMode}`;
  }, [isOwner, isSupervisor, isProfessional, currentRole, currentCompany, navMode]);

  const showFamilyDiscoveryTip =
    isAuthenticated &&
    !familyTipDismissed &&
    Array.isArray(familyMembers) &&
    familyMembers.length === 0;

  const dismissFamilyTip = useCallback(() => {
    safeSetItem('vinda_dismiss_family_tip', '1');
    setFamilyTipDismissed(true);
  }, []);

  return (
    <React.Fragment key={rolesKey}>
      <nav className="navbar-sticky">
        <div className="navbar-container">
          <div className="navbar-content">
            <div className="navbar-left">
              <Link to={logoTo} className="navbar-logo" aria-label="VINDA — Inicio">
                <VindaOrbitLoaderV3 {...NAVBAR_LOGO_CONFIG} />
              </Link>
              {canBusinessMode && (
                <div className="navbar-mode-wrapper">
                  <div
                    className="navbar-mode-toggle"
                    role="group"
                    aria-label="Contexto: Personal o Mi negocio"
                  >
                    <button
                      type="button"
                      className={navMode === 'personal' ? 'navbar-mode-toggle__btn navbar-mode-toggle__btn--active' : 'navbar-mode-toggle__btn'}
                      onClick={() => setNavMode('personal')}
                      aria-pressed={navMode === 'personal'}
                    >
                      Personal
                    </button>
                    <button
                      type="button"
                      className={navMode === 'business' ? 'navbar-mode-toggle__btn navbar-mode-toggle__btn--active' : 'navbar-mode-toggle__btn'}
                      onClick={() => setNavMode('business')}
                      aria-pressed={navMode === 'business'}
                    >
                      Mi negocio
                    </button>
                  </div>
                  <div className="navbar-context-hint">
                    Personal = tus turnos · Mi negocio = tu empresa
                  </div>
                </div>
              )}
              {navMode === 'personal' && (
              <div className="navbar-links">
                {/* 1. Calendario */}
                <Link
                  to="/client/agenda"
                  className={`navbar-link${location.pathname === '/client/agenda' ? ' navbar-link--active' : ''}`}
                >
                  <Calendar size={15} className="navbar-link__icon" />
                  Calendario
                </Link>

                {/* 2. Nuevo Turno */}
                <Link
                  to="/search"
                  className={`navbar-link${location.pathname.startsWith('/search') ? ' navbar-link--active' : ''}`}
                >
                  <Search size={15} className="navbar-link__icon" />
                  Nuevo Turno
                </Link>

                {/* 3. Negocios */}
                <Link
                  to="/companies"
                  className={`navbar-link${location.pathname.startsWith('/companies') || location.pathname.startsWith('/company/') ? ' navbar-link--active' : ''}`}
                >
                  <Building2 size={15} className="navbar-link__icon" />
                  Negocios
                </Link>

                {/* 4. Familiares */}
                <Link
                  to="/client/family-members"
                  className={`navbar-link${location.pathname.startsWith('/client/family-members') ? ' navbar-link--active' : ''}`}
                >
                  <Users size={15} className="navbar-link__icon" />
                  Familiares
                </Link>

                {/* 4. Novedades */}
                <Link
                  to="/client/feed"
                  className={`navbar-link${location.pathname === '/client/feed' ? ' navbar-link--active' : ''}`}
                >
                  <LayoutGrid size={15} className="navbar-link__icon" />
                  Novedades
                </Link>

                {/* R-41 F-10: CLIENT role users (registered via /consumer/register) need
                    nav entry points to their consumer surfaces post-login. Without these,
                    /consumer/home and /consumer/businesses are orphan routes. */}
                {user?.role === 'CLIENT' && (
                  <>
                    <Link
                      to="/consumer/home"
                      className={`navbar-link${location.pathname === '/consumer/home' ? ' navbar-link--active' : ''}`}
                    >
                      <User size={15} className="navbar-link__icon" />
                      Mi Cuenta
                    </Link>
                    <Link
                      to="/consumer/businesses"
                      className={`navbar-link${location.pathname === '/consumer/businesses' ? ' navbar-link--active' : ''}`}
                    >
                      <Building2 size={15} className="navbar-link__icon" />
                      Mis Negocios
                    </Link>
                  </>
                )}

                {/* 5. Más — dropdown */}
                <div ref={masRef} className="navbar-mas-wrapper">
                  <button
                    ref={masButtonRef}
                    type="button"
                    aria-haspopup="true"
                    aria-expanded={masOpen}
                    onClick={() => {
                      setMasOpen((prev) => {
                        if (!prev && masButtonRef.current) {
                          const rect = masButtonRef.current.getBoundingClientRect();
                          const dropdownHeight = 130;
                          const spaceBelow = window.innerHeight - rect.bottom;
                          setMasDropUp(spaceBelow < dropdownHeight);
                        }
                        return !prev;
                      });
                    }}
                    className={`navbar-mas-btn${masOpen ? ' navbar-mas-btn--open' : ''}`}
                  >
                    Más
                    <ChevronDown
                      size={13}
                      className={`navbar-mas-chevron${masOpen ? ' navbar-mas-chevron--open' : ''}`}
                    />
                  </button>
                  {masOpen && (
                    <div
                      role="menu"
                      className={`navbar-dropdown${masDropUp ? ' navbar-dropdown--above' : ' navbar-dropdown--below'}`}
                    >
                      <button
                        type="button"
                        onClick={() => {
                          setMasOpen(false);
                          if (feedbackEligible) {
                            navigate('/client/agenda?feedback=1');
                          } else {
                            // Toast inline sin dependencia de showToast en Navbar
                            const toastEl = document.createElement('div');
                            toastEl.textContent = '¡Ya calificaste todos tus turnos! Gracias.';
                            Object.assign(toastEl.style, {
                              position: 'fixed', bottom: '1.5rem', left: '50%',
                              transform: 'translateX(-50%)',
                              background: 'var(--color-surface-raised)', color: 'var(--color-text)',
                              padding: '0.6rem 1.25rem', borderRadius: '999px',
                              fontSize: '0.85rem', fontWeight: 500, zIndex: 9999,
                              boxShadow: 'var(--shadow-lg)',
                              border: '1px solid var(--color-border)',
                              pointerEvents: 'none',
                            });
                            document.body.appendChild(toastEl);
                            setTimeout(() => toastEl.remove(), 3500);
                          }
                        }}
                        role="menuitem"
                        className="navbar-mas-item"
                      >
                        <Star size={14} className="navbar-mas-item__icon" />
                        Danos tu opinión
                      </button>
                      <Link
                        to="/client/profile"
                        role="menuitem"
                        onClick={() => setMasOpen(false)}
                        className={`navbar-mas-item${location.pathname === '/client/profile' ? ' navbar-mas-item--active' : ''}`}
                      >
                        <User size={14} className="navbar-mas-item__icon" />
                        Perfil
                      </Link>
                      <Link
                        to="/ayuda"
                        role="menuitem"
                        onClick={() => setMasOpen(false)}
                        className={`navbar-mas-item${location.pathname === '/ayuda' ? ' navbar-mas-item--active' : ''}`}
                      >
                        <HelpCircle size={14} className="navbar-mas-item__icon" />
                        Ayuda
                      </Link>
                      <div className="navbar-dropdown__divider" />
                      <button
                        type="button"
                        onClick={handleLogout}
                        role="menuitem"
                        className="navbar-mas-item navbar-mas-item--danger"
                      >
                        <LogOut size={14} style={{ flexShrink: 0 }} />
                        Cerrar sesión
                      </button>
                    </div>
                  )}
                </div>
              </div>
              )}
            </div>
            <div className="navbar-right">
              <Link
                to="/ayuda"
                aria-label="Ayuda"
                title="Ayuda"
                className="navbar-right-help"
              >
                <HelpCircle size={22} strokeWidth={1.75} />
              </Link>
              {isAuthenticated && familyMembers.length > 0 && (
                <FamilyCalendarSwitcher />
              )}
              <ChatNavButton preferPersonalChat={navMode === 'personal' || scheduleOnlyPro} />
              <NotificationBell />
              {/* Theme toggle — sun/moon */}
              <button
                type="button"
                className="navbar-theme-toggle"
                onClick={handleThemeToggle}
                aria-label={currentTheme === 'dark' ? 'Cambiar a modo claro' : 'Cambiar a modo oscuro'}
                title={currentTheme === 'dark' ? 'Modo claro' : 'Modo oscuro'}
              >
                {currentTheme === 'dark' ? <Sun size={20} strokeWidth={1.75} /> : <Moon size={20} strokeWidth={1.75} />}
              </button>
              <UserMenu />
            </div>
          </div>
          {/* Links del modo personal — en mobile se muestran como barra scrollable debajo del header */}
          {navMode === 'personal' && (
            <div className="navbar-mobile-links" aria-label="Navegación personal">
              {/* 1. Calendario */}
              <Link
                to="/client/agenda"
                className={location.pathname === '/client/agenda' ? 'active' : ''}
              >
                <Calendar size={13} />
                Calendario
              </Link>
              {/* 2. Nuevo Turno */}
              <Link
                to="/search"
                className={location.pathname.startsWith('/search') ? 'active' : ''}
              >
                <Search size={13} />
                Nuevo Turno
              </Link>
              {/* 3. Negocios */}
              <Link
                to="/companies"
                className={location.pathname.startsWith('/companies') || location.pathname.startsWith('/company/') ? 'active' : ''}
              >
                <Building2 size={13} />
                Negocios
              </Link>
              {/* 4. Familiares */}
              <Link
                to="/client/family-members"
                className={location.pathname.startsWith('/client/family-members') ? 'active' : ''}
              >
                <Users size={13} />
                Familiares
              </Link>
              {/* 4. Novedades (del grupo "Más") */}
              <Link
                to="/client/feed"
                className={location.pathname === '/client/feed' ? 'active' : ''}
              >
                <LayoutGrid size={13} />
                Novedades
              </Link>
              {/* R-41 F-10: mobile entry points for CLIENT role (mirror desktop nav) */}
              {user?.role === 'CLIENT' && (
                <>
                  <Link
                    to="/consumer/home"
                    className={location.pathname === '/consumer/home' ? 'active' : ''}
                  >
                    <User size={13} />
                    Mi Cuenta
                  </Link>
                  <Link
                    to="/consumer/businesses"
                    className={location.pathname === '/consumer/businesses' ? 'active' : ''}
                  >
                    <Building2 size={13} />
                    Mis Negocios
                  </Link>
                </>
              )}
              {/* Perfil */}
              <Link
                to="/client/profile"
                className={location.pathname === '/client/profile' ? 'active' : ''}
              >
                <User size={13} />
                Perfil
              </Link>
              {/* Ayuda */}
              <Link
                to="/ayuda"
                className={location.pathname === '/ayuda' ? 'active' : ''}
              >
                <HelpCircle size={13} />
                Ayuda
              </Link>
            </div>
          )}
          {showFamilyDiscoveryTip && (
            <div className="navbar-family-discovery" role="region" aria-label="Consejo familiares">
              <p className="navbar-family-discovery__text">
                ¿Sabías que podés reservar para tu familia?
              </p>
              <Link to="/client/family-members" className="navbar-family-discovery__link">
                Conocer más
              </Link>
              <button
                type="button"
                className="navbar-family-discovery__close"
                onClick={dismissFamilyTip}
                aria-label="Cerrar aviso"
              >
                ×
              </button>
            </div>
          )}
        </div>
      </nav>

      {/* Subheader dinámico según rol del usuario
          REGLA SIMPLE: Si el usuario tiene un rol (OWNER/SUPERVISOR/PROFESSIONAL), 
          el subheader se muestra SIEMPRE, sin depender de currentRole */}
      {showBusinessSubheader && (
        <>
          {effectiveRole === 'OWNER' && <OwnerSubheader />}
          {effectiveRole === 'SUPERVISOR' && <SupervisorSubheader />}
          {effectiveRole === 'PROFESSIONAL' && <ProfessionalSubheader />}
        </>
      )}
    </React.Fragment>
  );
};

/**
 * Botón de chat en navbar con badge de mensajes no leídos.
 * Visible para TODOS los usuarios autenticados:
 *   - Clientes / Profesionales / Owners / Supervisores → todos tienen perfil de cliente.
 *   - Owners y supervisores son dirigidos a /owner/chat (chats del negocio);
 *     si quieren sus chats personales de cliente, también pueden usar /chat.
 */
const ChatNavButton = ({ preferPersonalChat = false }) => {
  const { isAuthenticated, isOwner, isSupervisor, isProfessional, currentRole } = useAuth();
  const navigate = useNavigate();
  const [unreadCount, setUnreadCount] = useState(0);

  const refreshUnread = useCallback(async () => {
    if (!isAuthenticated) return;
    try {
      const total = await getClientUnreadCount();
      setUnreadCount(total);
    } catch { /* silencioso */ }
  }, [isAuthenticated]);

  useEffect(() => {
    refreshUnread();
    const interval = setInterval(refreshUnread, 30000);
    return () => clearInterval(interval);
  }, [refreshUnread]);

  if (!isAuthenticated) return null;

  let destination = '/chat';
  let title = 'Mis mensajes';
  if (!preferPersonalChat) {
    if (isOwner || isSupervisor) {
      destination = '/owner/chat';
      title = 'Mensajes del negocio';
    } else if (isProfessional && currentRole === 'PROFESSIONAL') {
      destination = '/professional/chat';
      title = 'Mensajes de la sucursal';
    }
  }

  return (
    <button
      onClick={() => navigate(destination)}
      title={title}
      aria-label={title}
      className="navbar-chat-btn"
    >
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
        <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z" />
      </svg>
      {unreadCount > 0 && (
        <span className="navbar-chat-btn__badge">
          {unreadCount > 9 ? '9+' : unreadCount}
        </span>
      )}
    </button>
  );
};

export default Navbar;
