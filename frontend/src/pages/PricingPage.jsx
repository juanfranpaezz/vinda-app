import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Check,
  ChevronRight,
  ChevronDown,
  ArrowRight,
} from 'lucide-react';
import VindaOrbitLoaderV3 from '../components/VindaOrbitLoaderV3';
// F960 AFIP: DataFiscal badge required on all commercial pages (RG 1415/2003)
import DataFiscalBadge from '../components/legal/DataFiscalBadge';
import './PricingPage.css';

/* ── LOGO preset — [UX-LOCK] VINDA LOGO config (CEO decision 2026-04-08) ── */
const LOGO_PRESET_BASE = {
  speed: 0,
  strokeV: 36,
  strokeOrbit: 36,
  vAngle: 60,
  dotRadius: 33,
  orbitYOffset: -70,
  orbitScale: 0.96,
  outlineEnabled: true,
  outlineVWidth: 18,
  outlineOrbitWidth: 18,
  dotVisible: false,
  floatEnabled: false,
  backgroundColor: 'transparent',
  color: '#0f3a5a',
};

// 4 tiers per Pricing V3 (2026-04-19) — AGENDA replaced by ESENCIAL $9.900, no more $0 tier
/* ── Plan data ───────────────────────────────────────────────────────── */
const PLANS = [
  {
    id: 'esencial',
    name: 'Esencial',
    tagline: 'Para profesionales independientes que están empezando.',
    price: '$9.900',
    priceSuffix: '/mes',
    priceNote: '30 días gratis · Podés guardar tu tarjeta para que no se corte',
    featured: false,
    badge: null,
    ctaLabel: 'Probar gratis 30 días',
    ctaLink: '/register',
    ctaStyle: 'outline',
    features: [
      '1 profesional',
      '50 turnos por mes',
      'Agenda online 24/7',
      'Link de reserva propio',
      'App móvil para clientes',
    ],
  },
  {
    id: 'asistente',
    name: 'Asistente',
    tagline: 'Para negocios que quieren automatizar la atención al cliente.',
    price: '$29.900',
    priceSuffix: '/mes',
    priceNote: '30 días gratis · Podés guardar tu tarjeta para que no se corte',
    featured: false,
    badge: null,
    ctaLabel: 'Probar gratis 30 días',
    ctaLink: '/register',
    ctaStyle: 'outline',
    features: [
      'Hasta 3 profesionales',
      'Turnos ilimitados',
      'Asistente IA por WhatsApp y app',
      'Recordatorios automáticos',
      'Analytics básico',
      'Agenda online 24/7',
      'Link de reserva propio',
      'App móvil para clientes',
    ],
  },
  {
    id: 'secretaria',
    name: 'Secretaria',
    tagline: 'Para negocios en crecimiento con gestión de clientes.',
    price: '$59.900',
    priceSuffix: '/mes',
    priceNote: '30 días gratis · Podés guardar tu tarjeta para que no se corte',
    featured: true,
    badge: 'Más popular',
    ctaLabel: 'Probar gratis 30 días',
    ctaLink: '/register',
    ctaStyle: 'primary',
    features: [
      'Hasta 10 profesionales',
      'Turnos ilimitados',
      'Todo lo de Asistente',
      'Gestión de clientes y notas',
      'Agenda inteligente (smart scheduling)',
      'Membresías y planes de créditos',
      'Cobro de señas (MercadoPago)',
      'Panel de estadísticas avanzado',
      'Soporte por chat',
    ],
  },
  {
    id: 'oficina',
    name: 'Oficina',
    tagline: 'Para centros y franquicias con operación compleja.',
    price: '$99.900',
    priceSuffix: '/mes',
    priceNote: '30 días gratis · Podés guardar tu tarjeta para que no se corte',
    featured: false,
    badge: null,
    ctaLabel: 'Probar gratis 30 días',
    ctaLink: '/register',
    ctaStyle: 'outline',
    features: [
      'Profesionales ilimitados',
      'Turnos ilimitados',
      'Todo lo de Secretaria',
      'Módulo de finanzas y gastos',
      'Multi-sucursal',
      'Branding personalizado',
      'Soporte prioritario',
    ],
  },
];

// FAQs updated per Pricing V3 (2026-04-19) — removed $0 tier references, updated trial copy
/* ── FAQ data ────────────────────────────────────────────────────────── */
const FAQS = [
  {
    q: '¿Necesito tarjeta de crédito para empezar?',
    a: 'No. Los 30 días de prueba son completamente gratis. Al registrarte podés guardar tu tarjeta para que el servicio no se corte al finalizar el período, pero no es obligatorio para empezar.',
  },
  {
    q: '¿Qué pasa al terminar los 30 días gratis?',
    a: 'Si guardaste un método de pago, el cobro se realiza automáticamente al inicio del siguiente período. Si no guardaste tarjeta, te avisamos antes de que venza para que puedas hacerlo sin interrupciones.',
  },
  {
    q: '¿Puedo cambiar de plan cuando quiero?',
    a: 'Sí. Podés actualizar o cancelar tu plan en cualquier momento desde la configuración de tu cuenta. No hay contratos ni penalidades por cancelación.',
  },
  {
    q: '¿Qué incluye el plan Esencial?',
    a: 'El plan Esencial es ideal para profesionales independientes: incluye 1 profesional, hasta 50 turnos por mes, agenda online 24/7, link de reserva propio y app móvil para clientes. A $9.900/mes con 30 días gratis.',
  },
  {
    q: '¿Qué es el cobro de señas con MercadoPago?',
    a: 'Disponible desde el plan Secretaria. Podés configurar un monto de seña que el cliente paga al momento de reservar. Esto reduce las ausencias y asegura el ingreso de tu negocio. Los fondos se acreditan directamente en tu cuenta de MercadoPago.',
  },
  {
    q: '¿Los precios incluyen IVA?',
    a: 'Los precios mostrados son valores base. El tratamiento impositivo depende de la situación fiscal de cada negocio. Consultá con tu contador para más información.',
  },
  {
    q: '¿Cuántos profesionales puedo tener en el plan Oficina?',
    a: 'El plan Oficina no tiene límite de profesionales. Podés agregar todos los que necesites sin costo adicional, independientemente de si son 5, 10 o 50.',
  },
];

/* ── FAQ Item component ──────────────────────────────────────────────── */
function FaqItem({ q, a }) {
  const [open, setOpen] = useState(false);
  return (
    <div className="pp-faq__item">
      <button
        className={`pp-faq__question${open ? ' pp-faq__question--open' : ''}`}
        onClick={() => setOpen((v) => !v)}
        aria-expanded={open}
      >
        <span>{q}</span>
        <ChevronDown size={18} />
      </button>
      <div className={`pp-faq__answer${open ? ' pp-faq__answer--open' : ''}`} aria-hidden={!open}>
        <p className="pp-faq__answer-inner">{a}</p>
      </div>
    </div>
  );
}

/* ── Main component ──────────────────────────────────────────────────── */
function PricingPage() {
  return (
    <div className="pp">
      {/* ── Navbar ── */}
      <nav className="pp-nav" aria-label="Navegación principal">
        <div className="pp-nav__inner">
          <a href="/" className="pp-nav__brand" aria-label="VINDA inicio">
            {/* [UX-LOCK] Usa LOGO_PRESET_BASE (VINDA LOGO) a 32px — CEO decision 2026-04-08 */}
            <VindaOrbitLoaderV3 {...LOGO_PRESET_BASE} size={32} />
            <span className="pp-nav__wordmark">VINDA</span>
          </a>
          <div className="pp-nav__actions">
            <Link to="/login" className="pp-btn-ghost pp-nav__btn-login">
              Iniciar sesión
            </Link>
            {/* CEO 2026-05-06 refactor: single public registration entry → /register (consumer-first).
                Owner creates business post-login from /owner/create-business via UserMenu. */}
            <Link to="/register" className="pp-btn-primary">
              Empezar gratis <ChevronRight size={16} />
            </Link>
          </div>
        </div>
      </nav>

      {/* ── Hero ── */}
      <section className="pp-hero">
        <div className="pp-container">
          <span className="pp-hero__eyebrow">Planes y precios</span>
          <h1 className="pp-hero__headline">
            Planes simples.<br />
            <span>Sin letra chica.</span>
          </h1>
          <p className="pp-hero__subtitle">
            30 días gratis en todos los planes. Sin contratos anuales, sin sorpresas, cancelás cuando querés.
          </p>
        </div>
      </section>

      {/* ── Plans ── */}
      <section className="pp-section">
        <div className="pp-container">
          <div className="pp-pricing-grid">
            {PLANS.map((plan) => (
              <div
                key={plan.id}
                className={`pp-pricing-card${plan.featured ? ' pp-pricing-card--featured' : ''}`}
              >
                {plan.badge && (
                  <div className="pp-pricing-card__badge">{plan.badge}</div>
                )}

                <h2 className="pp-pricing-card__name">{plan.name}</h2>
                <p className="pp-pricing-card__tagline">{plan.tagline}</p>

                <div className="pp-pricing-card__price-block">
                  <div className="pp-pricing-card__price">
                    {plan.price}
                    {plan.priceSuffix && (
                      <span className="pp-pricing-card__price-suffix">{plan.priceSuffix}</span>
                    )}
                  </div>
                  <p className="pp-pricing-card__price-note">{plan.priceNote}</p>
                </div>

                <ul className="pp-pricing-card__features">
                  {plan.features.map((feat) => (
                    <li key={feat}>
                      <Check size={16} />
                      {feat}
                    </li>
                  ))}
                </ul>

                <Link
                  to={plan.ctaLink}
                  className={`pp-pricing-card__cta pp-pricing-card__cta--${plan.ctaStyle}`}
                >
                  {plan.ctaLabel}
                </Link>
              </div>
            ))}
          </div>

          <p className="pp-pricing-footer-note">
            Todos los planes incluyen la app para clientes y profesionales.
            30 días gratis · Sin tarjeta de crédito para empezar.
          </p>
        </div>
      </section>

      {/* ── FAQ ── */}
      <section className="pp-faq">
        <div className="pp-container">
          <div className="pp-section__header">
            <span className="pp-section__eyebrow">Preguntas frecuentes</span>
            <h2 className="pp-section__title">Todo lo que querés saber</h2>
          </div>
          <div className="pp-faq__list">
            {FAQS.map((faq) => (
              <FaqItem key={faq.q} q={faq.q} a={faq.a} />
            ))}
          </div>
        </div>
      </section>

      {/* ── CTA Final ── */}
      <section className="pp-cta-final">
        <div className="pp-container">
          <h2 className="pp-cta-final__title">
            Empezá hoy, gratis.
          </h2>
          <p className="pp-cta-final__subtitle">
            Sin tarjeta de crédito. Sin compromiso. Configurá tu agenda en menos de 5 minutos.
          </p>
          {/* CEO 2026-05-06 refactor: CTA final → /register (single public registration entry) */}
          <Link to="/register" className="pp-cta-final__btn">
            Probar gratis 30 días <ArrowRight size={18} />
          </Link>
          {/* 4 tiers per Pricing V3 (2026-04-19) — no more $0 tier, all plans have 30d trial */}
          <span className="pp-cta-final__meta">30 días gratis en todos los planes · Podés guardar tu tarjeta para que no se corte</span>
        </div>
      </section>

      {/* ── Footer ── */}
      <footer className="pp-footer">
        <div className="pp-footer__inner">
          <span className="pp-footer__brand">VINDA</span>
          <nav className="pp-footer__links" aria-label="Links del pie">
            <a href="/" className="pp-footer__link">Inicio</a>
            <Link to="/ayuda" className="pp-footer__link">Ayuda</Link>
            <Link to="/terms" className="pp-footer__link">Términos</Link>
            <Link to="/privacy" className="pp-footer__link">Privacidad</Link>
          </nav>
          {/* F960 AFIP: DataFiscal badge — pricing is a primary commercial page */}
          <DataFiscalBadge theme="dark" />
          <span className="pp-footer__copy">© 2026 VINDA. Todos los derechos reservados.</span>
        </div>
      </footer>
    </div>
  );
}

export default PricingPage;
