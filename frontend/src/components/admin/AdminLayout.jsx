import React, { useState } from 'react';
import { NavLink, Outlet, useLocation } from 'react-router-dom';
import {
  BarChart3,
  Building2,
  Users,
  Calendar,
  Heart,
  Wrench,
  Shield,
  ClipboardList,
  ChevronLeft,
  ChevronRight,
  ChevronDown,
  Menu,
  HelpCircle,
  X,
  Star,
  TrendingUp,
  DollarSign,
  Palette,
  Tag,
} from 'lucide-react';
import AdminSearch from './AdminSearch';
import './AdminLayout.css';

const NAV_ITEMS = [
  { to: '/admin', label: 'Dashboard', icon: BarChart3, end: true },
  { to: '/admin/metrics', label: 'Metricas', icon: TrendingUp },
  { to: '/admin/finance', label: 'Finanzas', icon: DollarSign },
  { to: '/admin/companies', label: 'Empresas', icon: Building2 },
  { to: '/admin/users', label: 'Usuarios', icon: Users },
  { to: '/admin/appointments', label: 'Turnos', icon: Calendar },
  { to: '/admin/health', label: 'Salud', icon: Heart },
  {
    label: 'Herramientas',
    icon: Wrench,
    submenu: [
      { to: '/admin/faqs', label: 'FAQs', icon: HelpCircle },
      { to: '/admin/loaders', label: 'Loaders', icon: Palette },
    ],
  },
  { to: '/admin/reviews', label: 'Reseñas', icon: Star },
  // W42: discount codes admin — was orphaned (no nav entry before 2026-04-25)
  { to: '/admin/discount-codes', label: 'Códigos de Descuento', icon: Tag },
  { to: '/admin/audit-log', label: 'Registro de Auditoría', icon: ClipboardList },
];

export default function AdminLayout() {
  const [collapsed, setCollapsed] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);
  const [openSubmenu, setOpenSubmenu] = useState('Herramientas');
  const location = useLocation();

  const toggleSubmenu = (label) => {
    setOpenSubmenu((prev) => (prev === label ? null : label));
  };

  const closeMobile = () => setMobileOpen(false);

  return (
    <div className="admin-layout">
      {/* Mobile overlay */}
      {mobileOpen && (
        <div
          className="admin-sidebar-overlay"
          onClick={closeMobile}
          aria-hidden="true"
        />
      )}

      {/* Sidebar */}
      <aside
        className={[
          'admin-sidebar',
          collapsed ? 'admin-sidebar--collapsed' : '',
          mobileOpen ? 'admin-sidebar--mobile-open' : '',
        ]
          .filter(Boolean)
          .join(' ')}
      >
        <div className="admin-sidebar__header">
          <span className="admin-sidebar__title">Admin Panel</span>
          <button
            type="button"
            className="admin-sidebar__toggle"
            onClick={() => setCollapsed((c) => !c)}
            aria-label={collapsed ? 'Expandir sidebar' : 'Colapsar sidebar'}
          >
            {collapsed ? <ChevronRight size={16} /> : <ChevronLeft size={16} />}
          </button>
        </div>

        <nav className="admin-sidebar__nav">
          {NAV_ITEMS.map((item) => {
            if (item.submenu) {
              const isSubActive = item.submenu.some((s) =>
                location.pathname.startsWith(s.to)
              );
              const isOpen = openSubmenu === item.label;
              return (
                <React.Fragment key={item.label}>
                  <button
                    type="button"
                    className={`admin-nav-item ${isSubActive ? 'admin-nav-item--active' : ''}`}
                    style={{ width: '100%', background: 'none', border: 'none', cursor: 'pointer', textAlign: 'left' }}
                    onClick={() => toggleSubmenu(item.label)}
                  >
                    <item.icon size={18} className="admin-nav-item__icon" />
                    <span className="admin-nav-item__label">{item.label}</span>
                    {!collapsed && (
                      <ChevronDown
                        size={14}
                        style={{
                          marginLeft: 'auto',
                          transform: isOpen ? 'rotate(180deg)' : 'none',
                          transition: 'transform 200ms',
                          flexShrink: 0,
                        }}
                      />
                    )}
                  </button>
                  <div
                    className={`admin-nav-submenu ${isOpen && !collapsed ? 'admin-nav-submenu--open' : ''}`}
                  >
                    {item.submenu.map((sub) => (
                      <NavLink
                        key={sub.to}
                        to={sub.to}
                        end
                        className={({ isActive }) =>
                          `admin-nav-subitem${isActive ? ' admin-nav-subitem--active' : ''}`
                        }
                        onClick={closeMobile}
                      >
                        <sub.icon size={14} />
                        {sub.label}
                      </NavLink>
                    ))}
                  </div>
                </React.Fragment>
              );
            }

            return (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.end}
                className={({ isActive }) =>
                  `admin-nav-item${isActive ? ' admin-nav-item--active' : ''}`
                }
                onClick={closeMobile}
              >
                <item.icon size={18} className="admin-nav-item__icon" />
                <span className="admin-nav-item__label">{item.label}</span>
              </NavLink>
            );
          })}
        </nav>
      </aside>

      {/* Main content */}
      <main className="admin-content">
        <div className="admin-topbar">
          <AdminSearch />
        </div>
        <Outlet />
      </main>

      {/* Mobile hamburger */}
      <button
        type="button"
        className="admin-mobile-menu-btn"
        onClick={() => setMobileOpen((o) => !o)}
        aria-label="Abrir menu"
      >
        {mobileOpen ? <X size={20} /> : <Menu size={20} />}
      </button>
    </div>
  );
}
