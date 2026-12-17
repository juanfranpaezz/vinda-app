import React, { useState, useRef, useEffect, useCallback, useId } from 'react';
import { ChevronDown } from 'lucide-react';
import './A02Select.css';

/**
 * A02Select — selector con búsqueda inline del design system VINDA.
 *
 * Patrón obligatorio para: servicio, profesional, sucursal, familiar.
 * [UX-LOCK] NO usar para horarios — esos usan agenda visual + slot card (CEO decisión 2026-05-10).
 *
 * Clase BEM raíz: .vinda-a02select (compatible con mocks del externo Claude Design).
 *
 * Props:
 *   options       {Array}    — lista de opciones. Cada item puede ser string o { [labelKey], [metaKey] }
 *   value         {any}      — opción actualmente seleccionada (objeto completo, no solo id)
 *   onChange      {Function} — callback(opción seleccionada) cuando el usuario elige
 *   label         {string}   — label visible arriba del campo (ej: "Servicio")
 *   required      {boolean}  — muestra asterisco * junto al label
 *   placeholder   {string}   — texto guía del input de búsqueda (ej: "Buscar servicio...")
 *   labelKey      {string}   — key del objeto a mostrar como texto principal (default: "label")
 *   metaKey       {string}   — key del objeto a mostrar como texto secundario (ej: "meta")
 *   searchFn      {Function} — función de búsqueda custom (opt, query) => boolean
 *                              si no se pasa, filtra por labelKey.toLowerCase().includes(query)
 *   disabled      {boolean}  — deshabilita el selector
 *   error         {string}   — mensaje de error (pinta borde rojo + muestra texto)
 *   className     {string}   — clase extra para el wrapper (optional)
 */
const A02Select = ({
  options = [],
  value = null,
  onChange,
  label,
  required = false,
  placeholder = 'Buscar...',
  labelKey = 'label',
  metaKey = null,
  searchFn = null,
  disabled = false,
  error = '',
  className = '',
}) => {
  const [isOpen, setIsOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [highlightedIndex, setHighlightedIndex] = useState(0);

  const containerRef = useRef(null);
  const inputRef = useRef(null);
  const listRef = useRef(null);

  // R-46: useId genera un ID único por instancia — necesario cuando hay múltiples A02Select en la misma página,
  // evita duplicar id="vinda-a02select-listbox" (violación HTML + rompe aria-controls)
  const instanceId = useId();
  const listboxId = `vinda-a02select-listbox-${instanceId}`;

  // ── Helpers ────────────────────────────────────────────────────────────────

  // Extrae el label de una opción, sea string u objeto
  const getLabel = useCallback((opt) => {
    if (opt == null) return '';
    if (typeof opt === 'string' || typeof opt === 'number') return String(opt);
    return String(opt[labelKey] ?? '');
  }, [labelKey]);

  // Extrae el meta de una opción (ej: "50 min · $35.000")
  const getMeta = useCallback((opt) => {
    if (!metaKey || opt == null || typeof opt === 'string') return null;
    return opt[metaKey] ?? null;
  }, [metaKey]);

  // ── Filtrado ───────────────────────────────────────────────────────────────

  const filteredOptions = options.filter((opt) => {
    if (!query) return true;
    if (searchFn) return searchFn(opt, query);
    return getLabel(opt).toLowerCase().includes(query.toLowerCase());
  });

  // ── Reset highlighted cuando cambia el query ───────────────────────────────
  useEffect(() => {
    setHighlightedIndex(0);
  }, [query]);

  // ── Click fuera cierra ─────────────────────────────────────────────────────
  // R-46: mousedown en lugar de click para que cierre ANTES de que el blur del input dispare
  useEffect(() => {
    const handleClickOutside = (e) => {
      if (containerRef.current && !containerRef.current.contains(e.target)) {
        setIsOpen(false);
        setQuery('');
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  // ── Scroll automático al item highlighted ──────────────────────────────────
  // R-46: necesario para listas largas — sin esto el usuario no ve el item resaltado con teclado
  useEffect(() => {
    if (!listRef.current) return;
    const highlighted = listRef.current.querySelector('.vinda-a02select__option--highlighted');
    if (highlighted) {
      highlighted.scrollIntoView({ block: 'nearest' });
    }
  }, [highlightedIndex]);

  // ── Handlers ───────────────────────────────────────────────────────────────

  const handleOpen = () => {
    if (disabled) return;
    setIsOpen(true);
    setQuery('');
    setTimeout(() => inputRef.current?.focus(), 0);
  };

  const handleSelect = (opt) => {
    onChange(opt);
    setIsOpen(false);
    setQuery('');
  };

  const handleKeyDown = (e) => {
    // Abrir con flecha o Enter cuando está cerrado
    if (!isOpen) {
      if (e.key === 'ArrowDown' || e.key === 'Enter' || e.key === ' ') {
        e.preventDefault();
        handleOpen();
      }
      return;
    }

    switch (e.key) {
      case 'ArrowDown':
        e.preventDefault();
        setHighlightedIndex((prev) =>
          prev < filteredOptions.length - 1 ? prev + 1 : prev
        );
        break;
      case 'ArrowUp':
        e.preventDefault();
        setHighlightedIndex((prev) => (prev > 0 ? prev - 1 : 0));
        break;
      case 'Enter':
        e.preventDefault();
        if (filteredOptions[highlightedIndex] !== undefined) {
          handleSelect(filteredOptions[highlightedIndex]);
        }
        break;
      case 'Tab':
      case 'Escape':
        e.preventDefault();
        setIsOpen(false);
        setQuery('');
        break;
      default:
        break;
    }
  };

  // ── Render ─────────────────────────────────────────────────────────────────

  const selectedLabel = value != null ? getLabel(value) : '';
  const hasError = Boolean(error);

  return (
    <div
      className={`vinda-a02select${className ? ` ${className}` : ''}`}
      ref={containerRef}
    >
      {/* Label */}
      {label && (
        <label className="vinda-a02select__label">
          {label}
          {required && (
            <span className="vinda-a02select__required" aria-hidden="true"> *</span>
          )}
        </label>
      )}

      {/* Field trigger */}
      <div
        className={[
          'vinda-a02select__field',
          isOpen ? 'vinda-a02select__field--open' : '',
          hasError ? 'vinda-a02select__field--error' : '',
          disabled ? 'vinda-a02select__field--disabled' : '',
        ].filter(Boolean).join(' ')}
        onClick={handleOpen}
        // a11y: el div actúa como botón combobox cuando está cerrado
        role="combobox"
        aria-haspopup="listbox"
        aria-expanded={isOpen}
        aria-label={label || placeholder}
      >
        {isOpen ? (
          // Input de búsqueda — visible solo cuando el dropdown está abierto
          <input
            ref={inputRef}
            type="text"
            className="vinda-a02select__search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onKeyDown={handleKeyDown}
            placeholder={placeholder}
            aria-autocomplete="list"
            aria-controls={listboxId}
            disabled={disabled}
            // R-46: stopPropagation previene que click en input reabra el dropdown al hacer toggle
            onClick={(e) => e.stopPropagation()}
          />
        ) : (
          // Valor seleccionado o placeholder cuando está cerrado
          <span className={`vinda-a02select__display${!selectedLabel ? ' vinda-a02select__display--placeholder' : ''}`}>
            {selectedLabel || placeholder}
          </span>
        )}

        <ChevronDown
          className={`vinda-a02select__icon${isOpen ? ' vinda-a02select__icon--open' : ''}`}
          size={16}
          aria-hidden="true"
        />
      </div>

      {/* Dropdown */}
      {isOpen && (
        <div
          id={listboxId}
          className="vinda-a02select__dropdown"
          role="listbox"
          aria-label={label || placeholder}
          ref={listRef}
        >
          {filteredOptions.length > 0 ? (
            filteredOptions.map((opt, idx) => {
              const optLabel = getLabel(opt);
              const optMeta = getMeta(opt);
              const isSelected = value != null && getLabel(value) === optLabel;
              const isHighlighted = idx === highlightedIndex;

              return (
                <button
                  key={idx}
                  type="button"
                  className={[
                    'vinda-a02select__option',
                    isSelected ? 'vinda-a02select__option--selected' : '',
                    isHighlighted ? 'vinda-a02select__option--highlighted' : '',
                  ].filter(Boolean).join(' ')}
                  role="option"
                  aria-selected={isSelected}
                  onClick={() => handleSelect(opt)}
                  onMouseEnter={() => setHighlightedIndex(idx)}
                >
                  <span className="vinda-a02select__option-label">{optLabel}</span>
                  {optMeta && (
                    <span className="vinda-a02select__option-meta">{optMeta}</span>
                  )}
                </button>
              );
            })
          ) : (
            // Empty state cuando no hay resultados de búsqueda
            <div className="vinda-a02select__empty" role="status" aria-live="polite">
              <span className="vinda-a02select__empty-icon" aria-hidden="true">⊘</span>
              <span className="vinda-a02select__empty-text">Sin resultados</span>
            </div>
          )}
        </div>
      )}

      {/* Error message */}
      {hasError && (
        <p className="vinda-a02select__error" role="alert">
          {error}
        </p>
      )}
    </div>
  );
};

export default A02Select;
