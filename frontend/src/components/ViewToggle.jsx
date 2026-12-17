import React, { useState, useRef, useEffect } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { UserCircle, User } from 'lucide-react';
import { useAuth } from '../state/AuthContext';
import Button from './ui/Button';
import './ViewToggle.css';

/**
 * Componente para cambiar entre vista profesional y vista cliente.
 * Aplica Single Responsibility Principle - solo maneja el cambio de vista.
 * 
 * Usa un patrón de estado local para manejar el dropdown.
 */
const ViewToggle = () => {
  const { isProfessional, isClient, user } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [isOpen, setIsOpen] = useState(false);
  const dropdownRef = useRef(null);

  // Cerrar dropdown al hacer click fuera
  useEffect(() => {
    const handleClickOutside = (event) => {
      if (dropdownRef.current && !dropdownRef.current.contains(event.target)) {
        setIsOpen(false);
      }
    };

    if (isOpen) {
      document.addEventListener('mousedown', handleClickOutside);
    }

    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
    };
  }, [isOpen]);

  // Determinar vista actual basada en la ruta
  const currentView = location.pathname.startsWith('/professional') 
    ? 'professional' 
    : 'client';

  // Solo mostrar si el usuario es profesional (puede cambiar a vista paciente)
  if (!isProfessional) {
    return null;
  }

  const handleToggleView = (view) => {
    setIsOpen(false);
    if (view === 'professional') {
      navigate('/professional/schedule');
    } else {
      navigate('/client/agenda');
    }
  };

  // WAVE-C2 fix CAT05-V044 (audit 2026-04-25): hex hardcoded -> tokens
  const buttonStyle = {
    padding: '0.5rem 1rem',
    fontSize: '0.875rem',
    fontWeight: '500',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    backgroundColor: currentView === 'professional' ? 'var(--color-primary)' : 'var(--color-bg-elevated)',
    color: currentView === 'professional' ? 'var(--color-text-inverse)' : 'var(--color-text)',
    cursor: 'pointer',
    transition: 'var(--transition-base)',
    position: 'relative',
  };

  // WAVE-C2 fix CAT05-V044 + V045 (audit 2026-04-25): tokens para zIndex/shadow/colors
  const dropdownStyle = {
    position: 'absolute',
    top: '100%',
    right: 0,
    marginTop: '0.5rem',
    backgroundColor: 'var(--color-bg-elevated)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    boxShadow: 'var(--shadow-md)',
    minWidth: '200px',
    zIndex: 'var(--z-dropdown)',
    display: isOpen ? 'block' : 'none',
  };

  const dropdownItemStyle = {
    padding: '0.75rem 1rem',
    fontSize: '0.875rem',
    color: 'var(--color-text)',
    cursor: 'pointer',
    transition: 'var(--transition-base)',
    borderBottom: '1px solid var(--color-border)',
  };

  const dropdownItemHoverStyle = {
    backgroundColor: 'var(--color-surface-hover)',
  };

  const activeItemStyle = {
    backgroundColor: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
  };

  return (
    <div className="vt-wrapper" ref={dropdownRef}>
      <button
        type="button"
        onClick={() => setIsOpen(!isOpen)}
        style={buttonStyle}
        onMouseEnter={(e) => {
          if (currentView === 'client') {
            e.target.style.backgroundColor = 'var(--color-surface-hover)';
          }
        }}
        onMouseLeave={(e) => {
          if (currentView === 'client') {
            e.target.style.backgroundColor = 'var(--color-bg-elevated)';
          }
        }}
      >
        {currentView === 'professional' ? <><UserCircle className="vinda-icon" size={16} /> Vista Profesional</> : <><User className="vinda-icon" size={16} /> Vista Cliente</>}
        <span className="vt-arrow">▼</span>
      </button>

      <div style={dropdownStyle}>
        <div
          style={{
            ...dropdownItemStyle,
            ...(currentView === 'professional' ? activeItemStyle : {}),
            borderTopLeftRadius: 'var(--radius-sm)',
            borderTopRightRadius: 'var(--radius-sm)',
          }}
          onClick={() => handleToggleView('professional')}
          onMouseEnter={(e) => {
            if (currentView !== 'professional') {
              Object.assign(e.currentTarget.style, dropdownItemHoverStyle);
            }
          }}
          onMouseLeave={(e) => {
            if (currentView !== 'professional') {
              e.currentTarget.style.backgroundColor = 'var(--color-bg-elevated)';
            }
          }}
        >
          <UserCircle className="vinda-icon" size={16} /> Vista Profesional
        </div>
        <div
          style={{
            ...dropdownItemStyle,
            ...(currentView === 'client' ? activeItemStyle : {}),
            borderBottom: 'none',
            borderBottomLeftRadius: 'var(--radius-sm)',
            borderBottomRightRadius: 'var(--radius-sm)',
          }}
          onClick={() => handleToggleView('client')}
          onMouseEnter={(e) => {
            if (currentView !== 'client') {
              Object.assign(e.currentTarget.style, dropdownItemHoverStyle);
            }
          }}
          onMouseLeave={(e) => {
            if (currentView !== 'client') {
              e.currentTarget.style.backgroundColor = 'var(--color-bg-elevated)';
            }
          }}
        >
          <User className="vinda-icon" size={16} /> Vista Cliente
        </div>
      </div>
    </div>
  );
};

export default ViewToggle;

