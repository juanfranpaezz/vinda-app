import React, { useState, useEffect, useRef, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { adminAPI } from '../../services/api/adminAPI';
import logger from '../../utils/logger';
import './AdminSearch.css';

const DEBOUNCE_MS = 300;

const ROLE_LABELS = {
  CLIENT: 'Cliente',
  ADMINISTRATOR: 'Admin',
  PROFESSIONAL: 'Profesional',
  OWNER: 'Dueño',
  SUPERVISOR: 'Supervisor',
};

const COMPANY_STATUS_LABELS = {
  ACTIVE: 'Activa',
  INACTIVE: 'Inactiva',
  SUSPENDED: 'Suspendida',
  PENDING: 'Pendiente',
};

const PLAN_STYLES = {
  AGENDA:     { bg: '#f3f4f6', color: '#6b7280' },
  ASISTENTE:  { bg: '#eef4f8', color: '#0f3a5a' },
  SECRETARIA: { bg: '#fef3c7', color: '#b45309' },
  OFICINA:    { bg: '#f3e8ff', color: '#7c3aed' },
};

export default function AdminSearch() {
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [results, setResults] = useState(null); // null = not searched yet
  const [loading, setLoading] = useState(false);
  const [open, setOpen] = useState(false);
  const [focusedIndex, setFocusedIndex] = useState(-1);

  const inputRef = useRef(null);
  const dropdownRef = useRef(null);
  const debounceRef = useRef(null);

  // Flatten results for keyboard nav
  const flatResults = results
    ? [
        ...(results.users || []).map((u) => ({ type: 'user', ...u })),
        ...(results.companies || []).map((c) => ({ type: 'company', ...c })),
      ]
    : [];

  const search = useCallback(async (q) => {
    if (!q.trim()) {
      setResults(null);
      setOpen(false);
      return;
    }
    setLoading(true);
    try {
      const data = await adminAPI.search(q.trim());
      setResults(data);
      setOpen(true);
      setFocusedIndex(-1);
    } catch (err) {
      logger.error('Admin search error:', err);
      setResults({ users: [], companies: [] });
      setOpen(true);
    } finally {
      setLoading(false);
    }
  }, []);

  const handleInputChange = (e) => {
    const val = e.target.value;
    setQuery(val);

    clearTimeout(debounceRef.current);
    debounceRef.current = setTimeout(() => {
      search(val);
    }, DEBOUNCE_MS);
  };

  const navigateTo = (item) => {
    setOpen(false);
    setQuery('');
    setResults(null);
    if (item.type === 'user') {
      navigate(`/admin/users/${item.id}`);
    } else {
      navigate(`/admin/companies/${item.id}`);
    }
  };

  const handleKeyDown = (e) => {
    if (!open) return;

    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setFocusedIndex((i) => Math.min(i + 1, flatResults.length - 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setFocusedIndex((i) => Math.max(i - 1, 0));
    } else if (e.key === 'Enter') {
      e.preventDefault();
      const target = focusedIndex >= 0 ? flatResults[focusedIndex] : flatResults[0];
      if (target) navigateTo(target);
    } else if (e.key === 'Escape') {
      setOpen(false);
    }
  };

  // Close on click outside
  useEffect(() => {
    const handler = (e) => {
      if (
        dropdownRef.current && !dropdownRef.current.contains(e.target) &&
        inputRef.current && !inputRef.current.contains(e.target)
      ) {
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', handler);
    return () => document.removeEventListener('mousedown', handler);
  }, []);

  // Cleanup debounce on unmount
  useEffect(() => () => clearTimeout(debounceRef.current), []);

  const hasResults = flatResults.length > 0;
  const noResults = results !== null && !hasResults && !loading;
  const hasUsers = results?.users?.length > 0;
  const hasCompanies = results?.companies?.length > 0;

  let flatIndex = 0;

  return (
    <div className="as-wrapper">
      <div className="as-input-wrap">
        <span className="as-icon">
          {loading ? (
            <span className="as-spinner" />
          ) : (
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
              <circle cx="11" cy="11" r="8" />
              <path d="m21 21-4.35-4.35" />
            </svg>
          )}
        </span>
        <input
          ref={inputRef}
          className="as-input"
          type="text"
          placeholder="Buscar usuarios, empresas..."
          value={query}
          onChange={handleInputChange}
          onKeyDown={handleKeyDown}
          onFocus={() => { if (results) setOpen(true); }}
          autoComplete="off"
        />
        {query && (
          <button
            className="as-clear"
            onClick={() => {
              setQuery('');
              setResults(null);
              setOpen(false);
              inputRef.current?.focus();
            }}
          >
            
          </button>
        )}
      </div>

      {open && (
        <div className="as-dropdown" ref={dropdownRef}>
          {noResults && (
            <div className="as-no-results">Sin resultados para "{query}"</div>
          )}

          {hasUsers && (
            <div className="as-section">
              <div className="as-section-label">Usuarios</div>
              {results.users.map((user) => {
                const isFocused = focusedIndex === flatIndex;
                const idx = flatIndex++;
                return (
                  <button
                    key={user.id}
                    className={`as-result-item ${isFocused ? 'as-result-focused' : ''}`}
                    onMouseEnter={() => setFocusedIndex(idx)}
                    onClick={() => navigateTo({ type: 'user', ...user })}
                  >
                    <div className="as-result-icon as-result-icon-user">
                      {(user.email || '?')[0].toUpperCase()}
                    </div>
                    <div className="as-result-info">
                      <div className="as-result-primary">{user.email}</div>
                      {user.fullName && (
                        <div className="as-result-secondary">{user.fullName}</div>
                      )}
                    </div>
                    <span className="as-result-tag as-tag-user">
                      {ROLE_LABELS[user.role] || user.role || 'Usuario'}
                    </span>
                  </button>
                );
              })}
            </div>
          )}

          {hasCompanies && (
            <div className="as-section">
              <div className="as-section-label">Empresas</div>
              {results.companies.map((company) => {
                const isFocused = focusedIndex === flatIndex;
                const idx = flatIndex++;
                const planStyle = PLAN_STYLES[company.plan] || { bg: '#f3f4f6', color: '#6b7280' };
                return (
                  <button
                    key={company.id}
                    className={`as-result-item ${isFocused ? 'as-result-focused' : ''}`}
                    onMouseEnter={() => setFocusedIndex(idx)}
                    onClick={() => navigateTo({ type: 'company', ...company })}
                  >
                    <div className="as-result-icon as-result-icon-company">
                      {(company.name || '?')[0].toUpperCase()}
                    </div>
                    <div className="as-result-info">
                      <div className="as-result-primary">{company.name}</div>
                      {company.status && (
                        <div className="as-result-secondary">{COMPANY_STATUS_LABELS[company.status] || company.status}</div>
                      )}
                    </div>
                    {company.plan && (
                      <span
                        className="as-result-tag"
                        style={{ background: planStyle.bg, color: planStyle.color }}
                      >
                        {company.plan}
                      </span>
                    )}
                  </button>
                );
              })}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
