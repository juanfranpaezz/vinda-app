import React, { useState, useRef, useEffect } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Settings, ChevronDown } from 'lucide-react';
import { useAuth } from '../../state/AuthContext';
import CompanyRoleSelector from '../CompanyRoleSelector';
import './SubheaderResponsive.css';
import './SupervisorSubheader.css';

/**
 * Subheader para usuarios con rol SUPERVISOR.
 * 
 * Muestra navegación para supervisión de la empresa:
 * - Selector de empresa/rol
 * - Mis Clientes
 * - Mis Profesionales
 * - Mis Sucursales
 * 
 * Similar al Owner pero sin gestión de horarios (puede agregarse después).
 */
const SupervisorSubheader = () => {
  const location = useLocation();
  const navigate = useNavigate();
  const { userRoles, currentCompany, currentRole, switchContext } = useAuth();
  const companies = userRoles?.companies || [];
  const [menuOpen, setMenuOpen] = useState(false);
  const menuRef = useRef(null);

  useEffect(() => {
    const handleClickOutside = (e) => {
      if (menuRef.current && !menuRef.current.contains(e.target)) {
        setMenuOpen(false);
      }
    };
    if (menuOpen) document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [menuOpen]);

  const subheaderStyle = {
    backgroundColor: 'var(--color-gray-100)',
    borderBottom: '1px solid var(--color-gray-200)',
  };

  const containerStyle = {
    maxWidth: '1200px',
    margin: '0 auto',
    padding: '0 1rem',
  };

  const contentStyle = {
    display: 'flex',
    gap: '0.4rem',
    padding: '0.5rem 0',
    minHeight: '36px',
    alignItems: 'center',
    justifyContent: 'space-between',
  };

  const linkStyle = (isActive) => ({
    padding: '0.4rem 0.75rem',
    fontSize: '0.8125rem',
    fontWeight: '500',
    color: isActive ? 'var(--color-black)' : 'var(--color-gray-500)',
    textDecoration: 'none',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
    borderBottom: isActive ? '2px solid var(--color-brand)' : '2px solid transparent',
    transition: 'all 200ms ease-in-out',
  });

  const handleMouseEnter = (e, isActive) => {
    if (!isActive) {
      e.target.style.backgroundColor = 'var(--color-gray-200)';
    }
  };

  const handleMouseLeave = (e, isActive) => {
    if (!isActive) {
      e.target.style.backgroundColor = 'transparent';
    }
  };

  return (
    <div style={subheaderStyle}>
      <div className="subheader-container" style={containerStyle}>
        <div className="subheader-content" style={contentStyle}>
          <div className="subheader-left subheader-left--flex">
            {companies.length > 0 && currentCompany && (
              <CompanyRoleSelector
                companies={companies}
                currentCompanyId={currentCompany.companyId}
                currentRole={currentRole}
                onSwitch={switchContext}
              />
            )}
            <div className="subheader-links">
            <Link
              to="/owner/home"
              style={linkStyle(location.pathname === '/owner/home')}
              onMouseEnter={(e) => handleMouseEnter(e, location.pathname === '/owner/home')}
              onMouseLeave={(e) => handleMouseLeave(e, location.pathname === '/owner/home')}
            >
              Resumen
            </Link>
            <Link
              to="/dashboard/clients"
              style={linkStyle(location.pathname.startsWith('/dashboard/clients'))}
              onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/dashboard/clients'))}
              onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/dashboard/clients'))}
            >
              Mis Clientes
            </Link>
            <Link
              to="/dashboard/professionals"
              style={linkStyle(location.pathname.startsWith('/dashboard/professionals'))}
              onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/dashboard/professionals'))}
              onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/dashboard/professionals'))}
            >
              Mis Profesionales
            </Link>
            <Link
              to="/dashboard/branches"
              style={linkStyle(location.pathname.startsWith('/dashboard/branches'))}
              onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/dashboard/branches'))}
              onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/dashboard/branches'))}
            >
              Mis Sucursales
            </Link>
            </div>
          </div>

          <div className="subheader-actions subheader-actions--rel" ref={menuRef}>
            <button
              onClick={() => setMenuOpen(!menuOpen)}
              style={{
                padding: '0.4rem 0.75rem',
                fontSize: '0.8rem',
                fontWeight: '600',
                color: 'var(--color-gray-700)',
                backgroundColor: menuOpen ? 'var(--color-gray-200)' : 'transparent',
                border: '1px solid var(--color-gray-300)',
                borderRadius: '4px',
                cursor: 'pointer',
                display: 'flex',
                alignItems: 'center',
                gap: '0.3rem',
                transition: 'background-color 150ms ease',
              }}
              onMouseEnter={(e) => { if (!menuOpen) e.currentTarget.style.backgroundColor = 'var(--color-gray-200)'; }}
              onMouseLeave={(e) => { if (!menuOpen) e.currentTarget.style.backgroundColor = menuOpen ? 'var(--color-gray-200)' : 'transparent'; }}
              aria-label="Configuración de empresa"
            >
              <Settings size={15} />
              <ChevronDown size={13} />
            </button>

            {menuOpen && (
              <div className="ssh-dropdown">
                {[
                  { section: 'Operación', items: [
                    { label: 'Mensajes empresa', path: '/owner/chat' },
                  ]},
                  { section: 'Configuración', items: [
                    { label: 'Clientes presenciales',  path: '/owner/walk-in-clients' },
                    { label: 'Turnos de última hora', path: '/dashboard/emergency-appointments' },
                    { label: 'Gestión de Strikes',  path: '/owner/strikes' },
                    { label: 'Bloqueo de clientes', path: '/owner/client-blocks' },
                  ]},
                ].map(({ section, items }) => (
                  <React.Fragment key={section}>
                    <div className="ssh-dropdown-section">
                      {section}
                    </div>
                    {items.map(({ label, path }) => (
                      <div
                        key={path}
                        onClick={() => { navigate(path); setMenuOpen(false); }}
                        style={{
                          padding: '0.55rem 1rem',
                          fontSize: '0.8125rem',
                          color: location.pathname.startsWith(path) ? 'var(--color-brand)' : 'var(--color-gray-700)',
                          fontWeight: location.pathname.startsWith(path) ? '600' : '400',
                          backgroundColor: location.pathname.startsWith(path) ? 'var(--color-blue-50)' : 'transparent',
                          cursor: 'pointer',
                          borderBottom: '1px solid var(--color-gray-50)',
                          transition: 'background-color 150ms ease',
                        }}
                        onMouseEnter={(e) => { e.currentTarget.style.backgroundColor = 'var(--color-gray-50)'; }}
                        onMouseLeave={(e) => { e.currentTarget.style.backgroundColor = location.pathname.startsWith(path) ? 'var(--color-blue-50)' : 'transparent'; }}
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
  );
};

export default SupervisorSubheader;

