import React, { useState, useEffect, useMemo } from 'react';
import { Link } from 'react-router-dom';
import { vindaFAQPublicAPI } from '../services/api/vindaFAQAPI';
import './HelpPage.css';

const UI = {
  es: {
    title: 'Centro de ayuda',
    search: 'Buscar preguntas…',
    noResults: 'No se encontraron resultados',
    lang: 'Idioma',
    esLabel: 'Español',
    enLabel: 'English',
    home: 'Inicio',
  },
  en: {
    title: 'Help center',
    search: 'Search questions…',
    noResults: 'No results found',
    lang: 'Language',
    esLabel: 'Spanish',
    enLabel: 'English',
    home: 'Home',
  },
};

function detectLocale() {
  if (typeof navigator === 'undefined') return 'es';
  const l = (navigator.language || 'es').substring(0, 2).toLowerCase();
  return l === 'en' ? 'en' : 'es';
}

export default function HelpPage() {
  const [locale, setLocale] = useState(detectLocale);
  const [categories, setCategories] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [search, setSearch] = useState('');
  const [openKey, setOpenKey] = useState(null);

  const t = UI[locale] || UI.es;

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    vindaFAQPublicAPI.getFAQs(locale)
      .then((data) => {
        if (!cancelled) setCategories(Array.isArray(data) ? data : []);
      })
      .catch((e) => {
        if (!cancelled) setError(e.message || 'No se pudieron cargar las preguntas frecuentes');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => { cancelled = true; };
  }, [locale]);

  const filteredFlat = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return null;
    const out = [];
    for (const cat of categories) {
      for (const faq of cat.faqs || []) {
        const hay = `${faq.question} ${faq.answer}`.toLowerCase();
        if (hay.includes(q)) {
          out.push({ ...faq, categoryName: cat.name });
        }
      }
    }
    return out;
  }, [categories, search]);

  const toggle = (key) => {
    setOpenKey((k) => (k === key ? null : key));
  };

  return (
    <div className="hp-page">
      <header className="hp-header">
        <Link to="/login" className="hp-header__logo">
          VINDA
        </Link>
        <div className="hp-header__controls">
          <label className="hp-header__lang-label">
            {t.lang}
            <select
              value={locale}
              onChange={(e) => setLocale(e.target.value)}
              className="hp-header__lang-select"
            >
              <option value="es">{t.esLabel}</option>
              <option value="en">{t.enLabel}</option>
            </select>
          </label>
          <Link to="/login" className="hp-header__home-link">{t.home}</Link>
        </div>
      </header>

      <main className="hp-main">
        <h1 className="hp-title">{t.title}</h1>
        <input
          type="search"
          placeholder={t.search}
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          className="hp-search"
        />

        {loading && <p className="hp-loading">…</p>}
        {error && <p className="hp-error">{error}</p>}

        {!loading && !error && filteredFlat && (
          <>
            <h2 className="hp-results-title">
              {t.search.replace('…', '')}
            </h2>
            {filteredFlat.length === 0 ? (
              <p className="hp-no-results">{t.noResults}</p>
            ) : (
              <div className="hp-faq-list">
                {filteredFlat.map((faq) => {
                  const key = `${faq.translationKey}-${faq.categoryName}`;
                  const open = openKey === key;
                  return (
                    <div key={key} className="hp-faq-item">
                      <button
                        type="button"
                        onClick={() => toggle(key)}
                        className={`hp-faq-btn${open ? ' hp-faq-btn--open' : ''}`}
                      >
                        <span>{faq.question}</span>
                        <span className="hp-faq-category">{faq.categoryName}</span>
                      </button>
                      {open && (
                        <div className="hp-faq-answer">
                          {faq.answer}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
          </>
        )}

        {!loading && !error && !filteredFlat && categories.map((cat) => (
          <section key={cat.slug} className="hp-category">
            <h2 className="hp-category__title">
              {cat.name}
            </h2>
            <div className="hp-faq-list">
              {(cat.faqs || []).map((faq) => {
                const key = `${cat.slug}-${faq.translationKey}`;
                const open = openKey === key;
                return (
                  <div key={key} className="hp-faq-item">
                    <button
                      type="button"
                      onClick={() => toggle(key)}
                      className={`hp-faq-btn${open ? ' hp-faq-btn--open' : ''}`}
                    >
                      {faq.question}
                    </button>
                    {open && (
                      <div className="hp-faq-answer">
                        {faq.answer}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </section>
        ))}
      </main>
    </div>
  );
}
