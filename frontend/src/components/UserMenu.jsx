import React, { useState, useRef, useEffect, useCallback } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import {
  User, Users, UserPlus, Building2, LogOut, ListOrdered, CreditCard,
  BookOpen, HelpCircle, Calendar, Palette, Shield, Star, X,
} from 'lucide-react';
import { useAuth } from '../state/AuthContext';
import { useFamilyContext } from '../state/FamilyContext';
import { useFriendsContext } from '../state/FriendsContext';
import { getMyLoyaltyCards } from '../services/api/loyaltyAPI';
import './UserMenu.css';

/* ---------------------------------------------------------------------------
   Component
   --------------------------------------------------------------------------- */
const UserMenu = () => {
  const { user, userRoles, logout } = useAuth();
  const { pendingRequestsCount } = useFamilyContext();
  const { incomingRequestCount } = useFriendsContext();
  const navigate = useNavigate();
  const location = useLocation();

  const [isOpen, setIsOpen] = useState(false);
  const [isVisible, setIsVisible] = useState(false); // controls CSS transition
  const [completedLoyaltyCount, setCompletedLoyaltyCount] = useState(0);

  const loyaltyCheckedRef = useRef(false);
  const closeButtonRef = useRef(null);
  const triggerRef = useRef(null);
  const panelRef = useRef(null);

  /* ── Open / Close helpers with animation ── */
  const openMenu = () => {
    setIsOpen(true);
    // slight delay so the element mounts before the CSS transition fires
    requestAnimationFrame(() => requestAnimationFrame(() => setIsVisible(true)));
  };

  const closeMenu = useCallback(() => {
    setIsVisible(false);
    // wait for slide-out animation to finish before unmounting
    const timer = setTimeout(() => setIsOpen(false), 300);
    return () => clearTimeout(timer);
  }, []);

  /* ── Loyalty data ── */
  useEffect(() => {
    if (isOpen && !loyaltyCheckedRef.current) {
      loyaltyCheckedRef.current = true;
      getMyLoyaltyCards()
        .then((cards) => {
          if (Array.isArray(cards)) {
            const completed = cards.filter((c) => c.completed && !c.redeemed).length;
            setCompletedLoyaltyCount(completed);
          }
        })
        .catch(() => {});
    }
  }, [isOpen]);

  /* ── Focus management: move focus into panel on open, back on close ── */
  useEffect(() => {
    if (isOpen && isVisible) {
      const t = setTimeout(() => closeButtonRef.current?.focus(), 50);
      return () => clearTimeout(t);
    }
  }, [isOpen, isVisible]);

  /* ── Escape key ── */
  useEffect(() => {
    if (!isOpen) return;
    const onKey = (e) => {
      if (e.key === 'Escape') {
        closeMenu();
        triggerRef.current?.focus();
      }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [isOpen, closeMenu]);

  /* ── Prevent body scroll while panel is open ── */
  useEffect(() => {
    if (isOpen) {
      document.body.style.overflow = 'hidden';
    } else {
      document.body.style.overflow = '';
    }
    return () => { document.body.style.overflow = ''; };
  }, [isOpen]);

  /* ── Navigation helper ── */
  const go = (path) => {
    navigate(path);
    closeMenu();
  };

  const handleLogout = () => {
    logout();
    navigate('/login');
    closeMenu();
  };

  /* ── Derived state ── */
  const showCreateCompany = (userRoles.companies?.length ?? 0) === 0;

  // EJE 18 (V1.0 Laura — 2026-05-22): SUPERVISOR → "Coordinador/a" en UI user menu.
  // Lógica isSupervisor sigue igual; solo cambia el string mostrado al owner-side.
  const roles = [
    userRoles.isOwner && 'Owner',
    userRoles.isSupervisor && 'Coordinador/a',
    userRoles.isProfessional && 'Profesional',
  ].filter(Boolean);

  /* ── Focus trap (Tab / Shift+Tab stays inside panel) ── */
  const handlePanelKeyDown = (e) => {
    if (e.key !== 'Tab' || !panelRef.current) return;
    const focusable = panelRef.current.querySelectorAll(
      'button:not([disabled]), [tabindex]:not([tabindex="-1"])'
    );
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (e.shiftKey) {
      if (document.activeElement === first) { e.preventDefault(); last.focus(); }
    } else {
      if (document.activeElement === last) { e.preventDefault(); first.focus(); }
    }
  };

  /* ── Render ── */
  return (
    <>
      {/* Trigger button */}
      <button
        ref={triggerRef}
        type="button"
        onClick={openMenu}
        className="um-trigger"
        aria-label="Abrir menú de usuario"
        aria-haspopup="dialog"
        aria-expanded={isOpen}
      >
        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <circle cx="12" cy="12" r="1" />
          <circle cx="12" cy="5" r="1" />
          <circle cx="12" cy="19" r="1" />
        </svg>
      </button>

      {/* Portal-like: overlay + panel rendered in-tree but fixed positioned */}
      {isOpen && (
        <>
          {/* Overlay */}
          <div
            className="um-overlay"
            style={{ opacity: isVisible ? 1 : 0 }}
            onClick={closeMenu}
            aria-hidden="true"
          />

          {/* Slide-in panel */}
          <div
            ref={panelRef}
            role="dialog"
            aria-modal="true"
            aria-label="Menú de usuario"
            className="um-panel"
            style={{ transform: isVisible ? 'translateX(0)' : 'translateX(100%)' }}
            onKeyDown={handlePanelKeyDown}
          >
            {/* Header */}
            <div className="um-panel-header">
              <div className="um-user-info">
                <div className="um-email">{user?.email}</div>
                {roles.length > 0 && (
                  <div className="um-roles">
                    {roles.map((role) => (
                      <span key={role} className="um-role-tag">{role}</span>
                    ))}
                  </div>
                )}
              </div>
              <button
                ref={closeButtonRef}
                type="button"
                onClick={() => { closeMenu(); triggerRef.current?.focus(); }}
                className="um-close-btn"
                aria-label="Cerrar menú"
              >
                <X size={16} />
              </button>
            </div>

            {/* Scrollable body */}
            <div className="um-body">

              {/* Mi cuenta */}
              <div className="um-section-label">Mi cuenta</div>

              <MenuItem
                icon={<HelpCircle size={16} />}
                label="Ayuda"
                active={location.pathname === '/ayuda'}
                onClick={() => go('/ayuda')}
              />
              <MenuItem
                icon={<User size={16} />}
                label="Ver mi perfil"
                active={location.pathname === '/client/profile'}
                onClick={() => go('/client/profile')}
              />
              <MenuItem
                icon={<Users size={16} />}
                label="Mis familiares"
                active={location.pathname === '/client/family-members'}
                onClick={() => go('/client/family-members')}
                badge={pendingRequestsCount > 0 ? pendingRequestsCount : null}
              />
              <MenuItem
                icon={<UserPlus size={16} />}
                label="Mis amigos"
                active={location.pathname === '/client/friends'}
                onClick={() => go('/client/friends')}
                badge={incomingRequestCount > 0 ? incomingRequestCount : null}
              />
              <MenuItem
                icon={<Calendar size={16} />}
                label="Coordinar horarios"
                active={location.pathname.startsWith('/client/coordination')}
                onClick={() => go('/client/coordination')}
              />
              <MenuItem
                icon={<Palette size={16} />}
                label="Colores del calendario"
                active={location.pathname === '/client/calendar-colors'}
                onClick={() => go('/client/calendar-colors')}
              />
              <MenuItem
                icon={<Shield size={16} />}
                label="Cuenta y seguridad"
                active={location.pathname === '/client/account'}
                onClick={() => go('/client/account')}
              />

              <div className="um-divider" />

              {/* Mis servicios */}
              <div className="um-section-label">Mis servicios</div>

              <MenuItem
                icon={<ListOrdered size={16} />}
                label="Listas de espera"
                active={location.pathname === '/client/waitlists'}
                onClick={() => go('/client/waitlists')}
              />
              <MenuItem
                icon={<CreditCard size={16} />}
                label="Mis créditos"
                active={location.pathname === '/client/credits'}
                onClick={() => go('/client/credits')}
              />
              <MenuItem
                icon={<BookOpen size={16} />}
                label="Mis clases"
                active={location.pathname === '/client/fixed-classes'}
                onClick={() => go('/client/fixed-classes')}
              />
              <MenuItem
                icon={<Star size={16} />}
                label="Mis sellos"
                active={location.pathname === '/client/loyalty'}
                onClick={() => go('/client/loyalty')}
                badge={completedLoyaltyCount > 0 ? completedLoyaltyCount : null}
                badgeSuccess
                badgeTitle={completedLoyaltyCount > 0 ? `${completedLoyaltyCount} tarjeta${completedLoyaltyCount !== 1 ? 's' : ''} lista${completedLoyaltyCount !== 1 ? 's' : ''} para canjear` : undefined}
              />
              <MenuItem
                icon={<CreditCard size={16} />}
                label="Mis membresías"
                active={location.pathname.startsWith('/client/memberships')}
                onClick={() => go('/client/memberships')}
              />

              <div className="um-divider" />

              {/* Sesión */}
              <div className="um-section-label">Sesión</div>

              {showCreateCompany && (
                // CEO 2026-05-06 refactor: wizard moved from public /registro-negocio to protected /owner/create-business.
                // CLIENT users without a company see this entry to start business registration post-login.
                <MenuItem
                  icon={<Building2 size={16} />}
                  label="Crear empresa"
                  active={location.pathname === '/owner/create-business'}
                  onClick={() => go('/owner/create-business')}
                />
              )}
              <MenuItem
                icon={<LogOut size={16} />}
                label="Cerrar sesión"
                active={false}
                muted
                onClick={handleLogout}
              />

              {/* Bottom safe area spacer */}
              <div className="um-spacer" />
            </div>
          </div>
        </>
      )}
    </>
  );
};

/* ---------------------------------------------------------------------------
   MenuItem — reusable row component
   --------------------------------------------------------------------------- */
const MenuItem = ({
  icon, label, active, onClick,
  badge = null, badgeSuccess = false, badgeTitle,
  muted = false,
}) => (
  <button
    type="button"
    onClick={onClick}
    className={`um-item${active ? ' um-item--active' : ''}${muted ? ' um-item--muted' : ''}`}
    aria-current={active ? 'page' : undefined}
  >
    {icon}
    <span className="um-item__label">{label}</span>
    {badge !== null && (
      <span className={`um-badge${badgeSuccess ? ' um-badge--success' : ''}`} title={badgeTitle}>
        {badge}
      </span>
    )}
  </button>
);

export default UserMenu;
