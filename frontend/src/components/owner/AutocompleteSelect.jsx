import React, { useState, useRef, useEffect } from 'react';
import './AutocompleteSelect.css';

/**
 * Select autocompletable con filtrado en tiempo real
 */
const AutocompleteSelect = ({ 
  value, 
  onChange, 
  options, 
  placeholder = 'Selecciona...',
  formatOption = (opt) => opt,
  disabled = false 
}) => {
  const [isOpen, setIsOpen] = useState(false);
  const [filter, setFilter] = useState('');
  const [highlightedIndex, setHighlightedIndex] = useState(0);
  const containerRef = useRef(null);

  // Filtrar opciones
  const filteredOptions = options.filter(opt => 
    formatOption(opt).toLowerCase().includes(filter.toLowerCase())
  );

  // Reset highlighted cuando cambian las opciones filtradas
  useEffect(() => {
    setHighlightedIndex(0);
  }, [filter]);

  // Cerrar al hacer click fuera
  useEffect(() => {
    const handleClickOutside = (e) => {
      if (containerRef.current && !containerRef.current.contains(e.target)) {
        setIsOpen(false);
        setFilter('');
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  const handleSelect = (option) => {
    onChange(option);
    setIsOpen(false);
    setFilter('');
  };

  const handleKeyDown = (e) => {
    if (!isOpen && (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'Enter')) {
      e.preventDefault();
      setIsOpen(true);
      return;
    }

    if (!isOpen) return;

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
        if (filteredOptions.length > 0 && filteredOptions[highlightedIndex]) {
          handleSelect(filteredOptions[highlightedIndex]);
        }
        break;
      case 'Escape':
        e.preventDefault();
        setIsOpen(false);
        setFilter('');
        break;
      default:
        break;
    }
  };

  return (
    <div className="autocomplete-select" ref={containerRef}>
      <input
        type="text"
        className="autocomplete-input"
        value={isOpen ? filter : (value ? formatOption(value) : '')}
        onChange={(e) => setFilter(e.target.value)}
        onFocus={() => setIsOpen(true)}
        onKeyDown={handleKeyDown}
        placeholder={placeholder}
        disabled={disabled}
      />
      {isOpen && (
        <div className="autocomplete-dropdown">
          {filteredOptions.length > 0 ? (
            filteredOptions.map((opt, idx) => (
              <div
                key={idx}
                className={`autocomplete-option ${opt === value ? 'selected' : ''} ${idx === highlightedIndex ? 'highlighted' : ''}`}
                onClick={() => handleSelect(opt)}
                onMouseEnter={() => setHighlightedIndex(idx)}
              >
                {formatOption(opt)}
              </div>
            ))
          ) : (
            <div className="autocomplete-empty">Sin resultados</div>
          )}
        </div>
      )}
    </div>
  );
};

export default AutocompleteSelect;

