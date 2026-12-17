import React, { useState, useRef, useEffect } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Settings, ChevronDown, MoreHorizontal } from 'lucide-react';
import { useAuth } from '../../state/AuthContext';
import CompanyRoleSelector from '../CompanyRoleSelector';
import WalkInBookingModal from '../owner/WalkInBookingModal';
import './SubheaderResponsive.css';

/**
 * Subheader para usuarios con rol OWNER.
 *
 * Muestra navegación para gestión completa de la empresa:
 * - Selector de empresa/rol (cuando tiene múltiples)
 * - Mis Clientes
 * - Mis Profesionales
 * - Mis Sucursales
 */
const OwnerSubheader = () => {
  const location = useLocation();
  const navigate = useNavigate();
  const { userRoles, currentCompany, currentRole, switchContext } = useAuth();
  const [menuOpen, setMenuOpen] = useState(false);
  const [moreOpen, setMoreOpen] = useState(false);
  const [showWalkInModal, setShowWalkInModal] = useState(false);
  const menuRef = useRef(null);
  const moreRef = useRef(null);

  useEffect(() => {
    const handleClickOutside = (e) => {
      if (menuRef.current && !menuRef.current.contains(e.target)) {
        setMenuOpen(false);
      }
      if (moreRef.current && !moreRef.current.contains(e.target)) {
        setMoreOpen(false);
      }
    };
    if (menuOpen || moreOpen) document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [menuOpen, moreOpen]);

  const companies = userRoles?.companies || [];

  const isMoreActive = (
    location.pathname.startsWith('/owner/loyalty') ||
    location.pathname.startsWith('/owner/memberships') ||
    location.pathname.startsWith('/owner/planes') ||
    location.pathname.startsWith('/owner/strikes') ||
    location.pathname.startsWith('/owner/reviews') ||
    // /owner/billing is also reachable from the Settings menu (sección Configuración)
    location.pathname.startsWith('/owner/billing')
  );

  return (
    <div className="osh-bar">
      <div className="subheader-container">
        <div className="subheader-content">
          <div className="subheader-left">
            {/* Selector de Empresa/Rol */}
            {companies.length > 0 && currentCompany && (
              <CompanyRoleSelector
                companies={companies}
                currentCompanyId={currentCompany.companyId}
                currentRole={currentRole}
                onSwitch={switchContext}
              />
            )}

            {/* Links de navegación */}
            <div className="subheader-links">
              <Link
                to="/owner/home"
                className={`osh-link${location.pathname === '/owner/home' ? ' osh-link--active' : ''}`}
              >
                Resumen
              </Link>
              <Link
                to="/dashboard/clients"
                className={`osh-link${location.pathname.startsWith('/dashboard/clients') ? ' osh-link--active' : ''}`}
              >
                Mis Clientes
              </Link>
              {/* F1-FE-1: "Mis Profesionales" → "Mi equipo" (2026-05-14) */}
              <Link
                to="/dashboard/professionals"
                className={`osh-link${location.pathname.startsWith('/dashboard/professionals') ? ' osh-link--active' : ''}`}
              >
                Mi equipo
              </Link>
              <Link
                to="/dashboard/branches"
                className={`osh-link${location.pathname.startsWith('/dashboard/branches') ? ' osh-link--active' : ''}`}
              >
                Mis Sucursales
              </Link>
              <Link
                to="/dashboard/services"
                className={`osh-link${location.pathname.startsWith('/dashboard/services') ? ' osh-link--active' : ''}`}
              >
                Mis Servicios
              </Link>
              {/* LF-8 W1-B: promovido fuera del dropdown "Más" — flujo onboarding crítico
                  pre-Laura (sin formulario configurado, primer cliente reserva mal).
                  Copy "Preguntas pre-reserva" describe el QUÉ (preguntas) + CUÁNDO (antes
                  de reservar), más explícito que el "Formulario pre-turno" anterior. */}
              <Link
                to="/owner/booking-form"
                className={`osh-link${location.pathname.startsWith('/owner/booking-form') ? ' osh-link--active' : ''}`}
              >
                Preguntas pre-reserva
              </Link>

              {/* Dropdown "Más" para features avanzadas de fidelización */}
              <div className="osh-more-wrap" ref={moreRef}>
                <button
                  onClick={() => setMoreOpen(!moreOpen)}
                  className={`osh-link${isMoreActive ? ' osh-link--active' : ''}`}
                  aria-label="Más opciones"
                >
                  Más
                  <MoreHorizontal size={14} />
                </button>

                {moreOpen && (
                  <div className="osh-dropdown">
                    {[
                      // LF-8 booking-form promovido a top-level (W1-B 2026-05-26) — onboarding crítico pre-Laura.
                      { label: 'Fidelidad',      path: '/owner/loyalty' },
                      { label: 'Membresías',     path: '/owner/memberships' },
                      { label: 'Planes',         path: '/owner/planes' },
                      { label: 'Penalizaciones', path: '/owner/strikes' },
                      { label: 'Reseñas',        path: '/owner/reviews' },
                    ].map(({ label, path }) => (
                      <div
                        key={path}
                        onClick={() => { navigate(path); setMoreOpen(false); }}
                        className={`osh-dropdown-item${location.pathname.startsWith(path) ? ' osh-dropdown-item--active' : ''}`}
                      >
                        {label}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>

          <div className="osh-actions subheader-actions">
            {/* WALKIN-UX: Acceso directo a reserva presencial */}
            {currentCompany?.companyId && (
              <button
                type="button"
                onClick={() => setShowWalkInModal(true)}
                className="osh-walkin-btn"
                aria-label="Nuevo turno presencial"
              >
                Nuevo turno presencial
              </button>
            )}

            {/* Menú de configuración avanzada (derecha) */}
            <div className="osh-more-wrap" ref={menuRef}>
              <button
                onClick={() => setMenuOpen(!menuOpen)}
                className={`osh-settings-btn${menuOpen ? ' osh-settings-btn--open' : ''}`}
                aria-label="Configuración de empresa"
              >
                <Settings size={15} />
                <ChevronDown size={13} />
              </button>

              {menuOpen && (
                <div className="osh-dropdown osh-dropdown--right">
                  {[
                    { section: 'Operación', items: [
                      { label: 'Estadísticas',           path: '/owner/stats' },
                      { label: 'Listas de espera',       path: '/dashboard/waitlist' },
                      ...(currentCompany?.companyId ? [
                        { label: 'Mi Muro público',      path: `/companies/${currentCompany.companyId}` },
                        { label: 'Muro y FAQs (editar)', path: '/owner/company-wall' },
                      ] : []),
                      { label: 'Mensajes empresa',       path: '/owner/chat' },
                    ]},
                    { section: 'Configuración', items: [
                      { label: 'Suscripción',             path: '/owner/billing' },
                      { label: 'Configuración',           path: '/owner/company-settings' },
                      { label: 'Planes / Paquetes',       path: '/owner/planes' },
                      { label: 'Programa de Fidelidad',   path: '/owner/loyalty' },
                      { label: 'Membresías',              path: '/owner/memberships' },
                      { label: 'Clases fijas',            path: '/owner/fixed-classes' },
                      { label: 'Suplencia',               path: '/owner/substitutions' },
                      { label: 'Clientes presenciales',   path: '/owner/walk-in-clients' },
                      { label: 'Turnos de última hora',   path: '/dashboard/emergency-appointments' },
                      { label: 'Gestión de Strikes',      path: '/owner/strikes' },
                    ]},
                  ].map(({ section, items }) => (
                    <React.Fragment key={section}>
                      <div className="osh-dropdown-section">{section}</div>
                      {items.map(({ label, path }) => (
                        <div
                          key={path}
                          onClick={() => { navigate(path); setMenuOpen(false); }}
                          className={`osh-dropdown-item${location.pathname.startsWith(path) ? ' osh-dropdown-item--active' : ''}`}
                        >
                          {label}
                        </div>
                      ))}
                    </React.Fragment>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      </div>

      <WalkInBookingModal
        isOpen={showWalkInModal}
        onClose={() => setShowWalkInModal(false)}
        onSuccess={() => setShowWalkInModal(false)}
      />
    </div>
  );
};

export default OwnerSubheader;
