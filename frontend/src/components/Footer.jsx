import React from 'react';
import { Link } from 'react-router-dom';
import { clearConsent } from '../utils/cookieConsent';
// F960 AFIP legal requirement: all Argentine online sellers must display DataFiscal badge (RG 1415/2003)
import DataFiscalBadge from './legal/DataFiscalBadge';
import './Footer.css';

const Footer = () => {
  const currentYear = new Date().getFullYear();

  /**
   * FIX-F1: AAIP 2023 — revocation must be as easy as granting (1 click).
   * Clears stored consent and dispatches event so App.jsx re-shows the banner.
   * clearConsent() removes vinda_cookie_consent from localStorage; event triggers state reset.
   */
  const handleManageCookies = () => {
    clearConsent();
    document.dispatchEvent(new CustomEvent('vinda:reopen-cookie-banner'));
  };

  return (
    <footer className="footer">
      <div className="footer-container">
        <div className="footer-brand">
          <span className="footer-logo">VINDA</span>
          <span className="footer-slogan">Facilita tu vida</span>
        </div>
        <nav className="footer-links" aria-label="Enlaces del pie">
          <Link to="/ayuda" className="footer-link">Ayuda</Link>
          <Link to="/client/agenda" className="footer-link">Mi agenda</Link>
          <Link to="/search" className="footer-link">Buscar</Link>
          <Link to="/client/feed" className="footer-link">Novedades</Link>
          <Link to="/privacy" className="footer-link">Privacidad</Link>
          <Link to="/terms" className="footer-link">Términos</Link>
          {/* FIX-F1: AAIP compliance — cookie revocation must be accessible without DevTools */}
          <button
            type="button"
            className="footer-link footer-link--button"
            onClick={handleManageCookies}
            aria-label="Gestionar preferencias de cookies"
          >
            Gestionar cookies
          </button>
        </nav>
        {/* F960 AFIP: DataFiscal badge required on all commercial pages (RG 1415/2003, Monotributista CUIT 20-45500278-9) */}
        <DataFiscalBadge theme="dark" />
        <div className="footer-copy">
          © {currentYear} VINDA
        </div>
      </div>
    </footer>
  );
};

export default Footer;
