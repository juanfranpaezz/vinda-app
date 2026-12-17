import React, { useState, useRef, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useFamilyContext } from '../state/FamilyContext';

/**
 * Dropdown en el header que permite cambiar el calendario activo
 * entre el propio usuario y alguno de sus familiares con gestión completa.
 *
 * Reglas de negocio (PO Fase 1B):
 * - Solo se muestran familiares sobre los que el usuario tiene gestión completa
 *   (reservar/cancelar por ellos): status DIRECT o (ACCEPTED + isDependent).
 * - Los de "solo ver" o "modo privado" no aparecen en este selector.
 * - Si no hay ninguno con gestión completa, el switcher no se muestra.
 * - Al seleccionar un familiar, navega a /client/agenda.
 */
const managementFilter = (m) =>
  m.status === 'DIRECT' || (m.status === 'ACCEPTED' && m.isDependent);

const FamilyCalendarSwitcher = () => {
  const { familyMembers, activeMember, selectActiveMember } = useFamilyContext();
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const dropdownRef = useRef(null);

  const managementMembers = familyMembers.filter(managementFilter);
  if (managementMembers.length === 0) return null;

  // Si el activo actual ya no está en la lista de gestión (ej. era "solo ver"), no mostrarlo como seleccionado
  const effectiveActiveMember =
    activeMember && managementMembers.some((m) => m.id === activeMember.id) ? activeMember : null;

  // Cerrar al hacer click fuera
  useEffect(() => {
    const handleClickOutside = (e) => {
      if (dropdownRef.current && !dropdownRef.current.contains(e.target)) {
        setOpen(false);
      }
    };
    if (open) document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [open]);

  const handleSelect = (member) => {
    selectActiveMember(member);
    setOpen(false);
    navigate('/client/agenda');
  };

  const handleSelectSelf = () => {
    selectActiveMember(null);
    setOpen(false);
    navigate('/client/agenda');
  };

  // ── Estilos ──────────────────────────────────────────────────────────────

  const containerStyle = {
    position: 'relative',
  };

  // WAVE-C2 fix CAT05-V021 (audit 2026-04-25): hex hardcoded migrados a tokens semánticos
  // (success / surface / border / text). El color "active" usa --color-success* family.
  const buttonStyle = {
    display: 'flex',
    alignItems: 'center',
    gap: '0.375rem',
    padding: '0.375rem 0.75rem',
    fontSize: '0.8rem',
    fontWeight: '600',
    color: effectiveActiveMember ? 'var(--color-success)' : 'var(--color-text-secondary)',
    backgroundColor: effectiveActiveMember ? 'var(--color-success-bg)' : 'var(--color-surface-hover)',
    border: effectiveActiveMember ? '1.5px solid var(--color-success-border)' : '1.5px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    transition: 'var(--transition-fast)',
    whiteSpace: 'nowrap',
  };

  const dropdownStyle = {
    position: 'absolute',
    top: 'calc(100% + 6px)',
    right: 0,
    minWidth: '220px',
    backgroundColor: 'var(--color-bg-elevated)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    boxShadow: 'var(--shadow-md)',
    zIndex: 'var(--z-dropdown)',
    overflow: 'hidden',
  };

  const sectionLabelStyle = {
    padding: '0.4rem 0.875rem',
    fontSize: '0.7rem',
    fontWeight: '700',
    color: 'var(--color-text-tertiary)',
    textTransform: 'uppercase',
    letterSpacing: '0.05em',
    backgroundColor: 'var(--color-surface)',
  };

  const itemBaseStyle = (isActive) => ({
    display: 'flex',
    alignItems: 'center',
    gap: '0.5rem',
    padding: '0.6rem 0.875rem',
    fontSize: '0.85rem',
    cursor: 'pointer',
    backgroundColor: isActive ? 'var(--color-success-bg)' : 'var(--color-bg-elevated)',
    color: isActive ? 'var(--color-success)' : 'var(--color-text-secondary)',
    fontWeight: isActive ? '600' : '400',
    transition: 'background-color 0.1s',
    borderLeft: isActive ? '3px solid var(--color-success)' : '3px solid transparent',
  });

  const badgeStyle = (isDependent) => ({
    marginLeft: 'auto',
    fontSize: '0.65rem',
    padding: '0.15rem 0.4rem',
    borderRadius: 'var(--radius-full)',
    fontWeight: '600',
    backgroundColor: isDependent ? 'var(--color-success-bg)' : 'var(--color-surface-hover)',
    color: isDependent ? 'var(--color-success)' : 'var(--color-text-secondary)',
    whiteSpace: 'nowrap',
  });

  return (
    <div style={containerStyle} ref={dropdownRef}>
      <button
        style={buttonStyle}
        onClick={() => setOpen((prev) => !prev)}
        title="Cambiar calendario de familiar"
      >
        {effectiveActiveMember ? ` ${effectiveActiveMember.name}` : ' Mi calendario'}
        <span style={{ fontSize: '0.65rem', marginLeft: '2px' }}>▼</span>
      </button>

      {open && (
        <div style={dropdownStyle}>
          <div style={sectionLabelStyle}>Ver calendario de</div>

          {/* Opción: propio */}
          <div
            style={itemBaseStyle(!effectiveActiveMember)}
            onClick={handleSelectSelf}
            onMouseEnter={(e) => {
              // WAVE-C2 fix CAT05-V021: hover usa --color-surface en lugar de #f9fafb
              if (effectiveActiveMember) e.currentTarget.style.backgroundColor = 'var(--color-surface)';
            }}
            onMouseLeave={(e) => {
              if (effectiveActiveMember) e.currentTarget.style.backgroundColor = 'var(--color-bg-elevated)';
            }}
          >
            <span></span>
            <span>Mi propio calendario</span>
          </div>

          {/* Familiares con gestión completa (DIRECT o ACCEPTED + isDependent) — todos tienen gestión */}
          {managementMembers.map((m) => (
            <div
              key={m.id}
              style={itemBaseStyle(effectiveActiveMember?.id === m.id)}
              onClick={() => handleSelect(m)}
              onMouseEnter={(e) => {
                if (effectiveActiveMember?.id !== m.id)
                  e.currentTarget.style.backgroundColor = 'var(--color-surface)';
              }}
              onMouseLeave={(e) => {
                if (effectiveActiveMember?.id !== m.id)
                  e.currentTarget.style.backgroundColor = 'var(--color-bg-elevated)';
              }}
            >
              <span>{m.isMinor ? '' : ''}</span>
              <span style={{ flex: 1 }}>{m.fullName}</span>
              <span style={badgeStyle(true)}>Gestión</span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

export default FamilyCalendarSwitcher;

