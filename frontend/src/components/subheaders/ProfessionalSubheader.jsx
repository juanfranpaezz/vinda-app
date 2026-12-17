import React, { useState, useEffect } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import CompanyRoleSelector from '../CompanyRoleSelector';
import { scheduleRequestsAPI } from '../../utils/scheduleManagementAPI';

/**
 * Subheader para usuarios con rol PROFESSIONAL.
 * 
 * Muestra navegación para trabajo profesional:
 * - Selector de empresa/rol
 * - Mi Calendario
 * - Mis Clientes
 * - Mis Empresas
 * - Mi Disponibilidad
 * - Solicitudes de Horarios (con badge si hay pendientes)
 */
const ProfessionalSubheader = () => {
  const location = useLocation();
  const { userRoles, currentCompany, currentRole, switchContext } = useAuth();
  const companies = userRoles?.companies || [];
  const scheduleOnly =
    currentCompany?.role === 'PROFESSIONAL' && currentCompany?.scheduleOnly === true;
  const [pendingRequestsCount, setPendingRequestsCount] = useState(0);

  // Load pending schedule requests count for badge
  useEffect(() => {
    let cancelled = false;
    const loadCount = async () => {
      try {
        const data = await scheduleRequestsAPI.getPendingRequests();
        if (!cancelled) {
          const count = Array.isArray(data) ? data.length : (data?.content?.length ?? 0);
          setPendingRequestsCount(count);
        }
      } catch {
        // Silently ignore errors — badge is non-critical
      }
    };
    loadCount();
    // Refresh every 2 minutes
    const interval = setInterval(loadCount, 2 * 60 * 1000);
    return () => { cancelled = true; clearInterval(interval); };
  }, [currentCompany?.companyId]);

  const subheaderStyle = {
    // B-01 fix: --color-gray-100/200 no existen en tokens.css → reemplazar por tokens canónicos.
    backgroundColor: 'var(--color-surface)',
    borderBottom: '1px solid var(--color-border)',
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
    flexWrap: 'wrap',
  };

  const linkStyle = (isActive) => ({
    padding: '0.4rem 0.75rem',
    fontSize: '0.8125rem',
    fontWeight: '500',
    // B-01 fix: --color-black y --color-gray-500 no existen → usar --color-text y --color-text-muted.
    // --color-brand no existe → usar --color-role-professional (token esmeralda CEO 2026-05-17 Q1=ESMERALDA).
    color: isActive ? 'var(--color-text)' : 'var(--color-text-muted)',
    textDecoration: 'none',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
    borderBottom: isActive ? '2px solid var(--color-role-professional)' : '2px solid transparent',
    transition: 'all 200ms ease-in-out',
    whiteSpace: 'nowrap',
  });

  const handleMouseEnter = (e, isActive) => {
    if (!isActive) {
      // B-01 fix: --color-gray-200 no existe → usar --color-surface-hover.
      e.target.style.backgroundColor = 'var(--color-surface-hover)';
    }
  };

  const handleMouseLeave = (e, isActive) => {
    if (!isActive) {
      e.target.style.backgroundColor = 'transparent';
    }
  };

  return (
    <div style={subheaderStyle}>
      <div style={containerStyle}>
        <div style={contentStyle}>
          {/* Selector de Empresa/Rol */}
          {companies.length > 0 && currentCompany && (
            <CompanyRoleSelector
              companies={companies}
              currentCompanyId={currentCompany.companyId}
              currentRole={currentRole}
              onSwitch={switchContext}
            />
          )}
          
          <Link
            to="/professional/schedule"
            style={linkStyle(location.pathname.startsWith('/professional/schedule'))}
            onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/professional/schedule'))}
            onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/professional/schedule'))}
          >
            Mi Calendario
          </Link>
          <Link
            to="/professional/my-week"
            style={linkStyle(location.pathname.startsWith('/professional/my-week'))}
            onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/professional/my-week'))}
            onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/professional/my-week'))}
          >
            Mi horario
          </Link>
          <Link
            to="/professional/absences"
            style={linkStyle(location.pathname.startsWith('/professional/absences'))}
            onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/professional/absences'))}
            onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/professional/absences'))}
          >
            Mis ausencias
          </Link>
          {!scheduleOnly && (
          <Link
            to="/professional/clients"
            style={linkStyle(location.pathname.startsWith('/professional/clients'))}
            onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/professional/clients'))}
            onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/professional/clients'))}
          >
            Mis Clientes
          </Link>
          )}
          {!scheduleOnly && (
          <Link
            to="/professional/chat"
            style={linkStyle(location.pathname.startsWith('/professional/chat'))}
            onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/professional/chat'))}
            onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/professional/chat'))}
          >
            Mensajes
          </Link>
          )}
          <Link
            to="/professional/schedule-requests"
            style={{ ...linkStyle(location.pathname.startsWith('/professional/schedule-requests')), position: 'relative', display: 'inline-flex', alignItems: 'center', gap: '0.3rem' }}
            onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/professional/schedule-requests'))}
            onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/professional/schedule-requests'))}
          >
            Solicitudes de Horarios
            {pendingRequestsCount > 0 && (
              <span style={{
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
                minWidth: '16px',
                height: '16px',
                padding: '0 4px',
                // B-01 fix: '#dc2626' hardcoded → var(--color-error) para respetar design system.
                background: 'var(--color-error)',
                color: 'var(--color-text-inverse)',
                borderRadius: '999px',
                fontSize: '0.65rem',
                fontWeight: 700,
                lineHeight: 1,
              }}>
                {pendingRequestsCount > 99 ? '99+' : pendingRequestsCount}
              </span>
            )}
          </Link>
          {!scheduleOnly && (
          <Link
            to="/professional/stats"
            style={linkStyle(location.pathname.startsWith('/professional/stats'))}
            onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/professional/stats'))}
            onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/professional/stats'))}
          >
            Estadísticas
          </Link>
          )}
          {/* LF-7 Q4=A (2026-05-16, modelo Laura): dashboard "Mis cobros" del profesional empleado */}
          {!scheduleOnly && (
          <Link
            to="/professional/payouts"
            style={linkStyle(location.pathname.startsWith('/professional/payouts'))}
            onMouseEnter={(e) => handleMouseEnter(e, location.pathname.startsWith('/professional/payouts'))}
            onMouseLeave={(e) => handleMouseLeave(e, location.pathname.startsWith('/professional/payouts'))}
          >
            Mis cobros
          </Link>
          )}
          {/* Settings link — active on both /professional/settings and /settings/integrations (GCal callback) */}
          <Link
            to="/professional/settings"
            style={linkStyle(
              location.pathname.startsWith('/professional/settings') ||
              location.pathname.startsWith('/settings/integrations')
            )}
            onMouseEnter={(e) => handleMouseEnter(e,
              location.pathname.startsWith('/professional/settings') ||
              location.pathname.startsWith('/settings/integrations')
            )}
            onMouseLeave={(e) => handleMouseLeave(e,
              location.pathname.startsWith('/professional/settings') ||
              location.pathname.startsWith('/settings/integrations')
            )}
          >
            Configuración
          </Link>
        </div>
      </div>
    </div>
  );
};

export default ProfessionalSubheader;

