import React, { useRef, useEffect, useState, useCallback } from 'react';
import { Link, Navigate } from 'react-router-dom';
import {
  Calendar,
  Globe,
  Bell,
  Users,
  Layers,
  GitBranch,
  Clock,
  BarChart2,
  Check,
  ChevronRight,
  ArrowRight,
  Star,
  MessageCircle,
  ChevronDown,
  Shield,
  Smartphone,
  LayoutDashboard,
} from 'lucide-react';
import { useAuth } from '../state/AuthContext';
import LoadingSpinner from '../components/ui/LoadingSpinner';
import VindaOrbitLoaderV3 from '../components/VindaOrbitLoaderV3';
import { getTopPublicReviews } from '../services/api/reviewsAPI';
// F960 AFIP: DataFiscal badge required on all commercial pages (RG 1415/2003)
import DataFiscalBadge from '../components/legal/DataFiscalBadge';
import './LandingPageV3.css';

/* ── ScrollReveal — IntersectionObserver-based reveal ────────────────── */
function ScrollReveal({ children, delay = 0, className = '' }) {
  const ref = useRef(null);
  const [visible, setVisible] = useState(false);

  useEffect(() => {
    // Skip animation on reduced-motion preference
    const motionQuery = window.matchMedia('(prefers-reduced-motion: reduce)');
    if (motionQuery.matches) {
      setVisible(true);
      return;
    }
    const el = ref.current;
    if (!el) return;
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (entry.isIntersecting) {
          setVisible(true);
          observer.unobserve(el);
        }
      },
      { threshold: 0.1, rootMargin: '0px 0px -40px 0px' }
    );
    observer.observe(el);
    return () => observer.disconnect();
  }, []);

  return (
    <div
      ref={ref}
      className={`scroll-reveal${visible ? ' revealed' : ''}${className ? ' ' + className : ''}`}
      style={delay ? { transitionDelay: `${delay}ms` } : undefined}
    >
      {children}
    </div>
  );
}


/* ── DeviceBrowserFrame — browser mockup with stock image ─────────────── */
function DeviceBrowserFrame() {
  return (
    <div className="device-browser" role="img" aria-label="Vista previa del dashboard de VINDA">
      <div className="device-browser__bar">
        <span className="device-browser__url-bar" aria-hidden="true">vinda.app</span>
      </div>
      <div className="device-browser__content device-browser__content--image">
        <img
          src="/images/stock/hero-banner-1200x600.jpg"
          alt="Panel de gestión VINDA"
          className="device-browser__screenshot"
        />
      </div>
    </div>
  );
}

/* ── DevicePhoneFrame — phone mockup with stock image ─────────────────── */
function DevicePhoneFrame() {
  return (
    <div className="device-phone" role="img" aria-label="Vista previa de la app de reservas de VINDA">
      <div className="device-phone__status-bar">
        <span className="device-phone__notch" aria-hidden="true" />
      </div>
      <div className="device-phone__content device-phone__content--image">
        <img
          src="/images/stock/business-salon-400x300.jpg"
          alt="Reservá tu turno desde el celular"
          className="device-phone__screenshot"
        />
      </div>
      <div className="device-phone__home-bar">
        <span className="device-phone__home-indicator" aria-hidden="true" />
      </div>
    </div>
  );
}

/* ── PublicHomeRoute (exportado — usado por App.jsx) ─────────────────── */
export function PublicHomeRoute() {
  const { isAuthenticated, loading, getRoleHomePath, currentRole } = useAuth();
  if (loading) {
    return (
      <div className="lp-loading-center">
        <LoadingSpinner />
      </div>
    );
  }
  if (isAuthenticated) {
    // CAT04-003: redirect to the correct home path for the user's actual role.
    // Previously hardcoded to /client/agenda, causing OWNER/ADMIN/PROFESSIONAL
    // to land in the client view when clicking the logo or navigating to "/".
    // Guard: getRoleHomePath returns '/' for CLIENT/unknown roles which would
    // cause an infinite redirect loop here — fallback to /client/agenda instead.
    const rawPath = (getRoleHomePath && currentRole) ? getRoleHomePath(currentRole) : null;
    const homePath = (rawPath && rawPath !== '/') ? rawPath : '/client/agenda';
    return <Navigate to={homePath} replace />;
  }
  return <LandingPage />;
}

/* ── LOGO preset config aprobado por CEO ────────────────────────────── */
// [UX-LOCK] Logo color is dynamic: #e0f2fe on dark bg (visible), #0f3a5a on light.
// Resolved from data-theme attribute at render time so it works after theme.js init.
function getLogoColor() {
  const theme = document.documentElement.getAttribute('data-theme') || 'dark';
  return theme === 'dark' ? '#e0f2fe' : '#0f3a5a';
}

const LOGO_PRESET_BASE = {
  size: 120,
  speed: 2.4,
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
};

const WA_LINK =
  'https://wa.me/5492235517440?text=Hola!%20Me%20interesa%20VINDA%20para%20mi%20negocio.%20%C2%BFMe%20cuentan%20m%C3%A1s%3F';

/* ── Datos de contenido ──────────────────────────────────────────────── */
const HOW_IT_WORKS = [
  {
    step: '01',
    icon: <Users size={28} aria-hidden="true" />,
    title: 'Registrá tu negocio',
    desc: 'Creá tu cuenta en minutos. Configurá tus servicios, horarios y profesionales desde el panel de administración.',
  },
  {
    step: '02',
    icon: <Calendar size={28} aria-hidden="true" />,
    title: 'Configurá tu agenda',
    desc: 'Personalizá los turnos disponibles, la duración de cada servicio y las reglas de cancelación que mejor se adapten a tu negocio.',
  },
  {
    step: '03',
    icon: <Bell size={28} aria-hidden="true" />,
    title: 'Recibí reservas',
    desc: 'Tus clientes reservan online 24/7. VINDA envía recordatorios automáticos para reducir las ausencias.',
  },
];

// Bento grid layout:
// Row 1: LARGE (Agenda inteligente, 2col) | small (Recordatorios, 1col)
// Row 2: small (Gestión clientes, 1col)   | LARGE (Reservas online, 2col)
// Row 3: small (Clases grupales, 1col)    | small (Múltiples sucursales, 1col)
const FEATURES_BENTO = [
  {
    icon: <Calendar size={28} aria-hidden="true" />,
    title: 'Agenda inteligente',
    desc: 'Visualizá y administrá todos tus turnos desde una sola pantalla, por día, semana o mes. Filtrá por profesional, servicio o sede sin perder el hilo.',
    size: 'large', // spans 2 columns
    placeholder: 'Vista del calendario',
    placeholderIcon: <Calendar size={40} aria-hidden="true" />,
  },
  {
    icon: <Bell size={24} aria-hidden="true" />,
    title: 'Recordatorios automáticos',
    desc: 'Notificaciones automáticas que reducen ausencias y cancelaciones de último momento.',
    size: 'small',
  },
  {
    icon: <Users size={24} aria-hidden="true" />,
    title: 'Gestión de clientes',
    desc: 'Historial completo, notas y seguimiento de cada cliente en un solo lugar.',
    size: 'small',
  },
  {
    icon: <Globe size={28} aria-hidden="true" />,
    title: 'Reservas online 24/7',
    desc: 'Tus clientes reservan cuando quieren — desde el celular, sin llamarte, sin importar la hora.',
    size: 'large', // spans 2 columns
    placeholder: 'Reservá tu turno desde el celular',
    placeholderIcon: <Smartphone size={40} aria-hidden="true" />,
  },
  {
    icon: <Layers size={24} aria-hidden="true" />,
    title: 'Clases grupales',
    desc: 'Actividades con cupo, listas de espera automáticas y control de asistencia.',
    size: 'small',
  },
  {
    icon: <GitBranch size={24} aria-hidden="true" />,
    title: 'Múltiples sucursales',
    desc: 'Gestioná todas tus sedes y profesionales desde una sola cuenta.',
    size: 'small',
  },
];

// Pricing V3 (2026-04-19): Esencial $9.900 replaces free Agenda tier — aligns with PricingPage.jsx
// Pricing CTAs point to /register (single public registration entry — CEO 2026-05-06 refactor).
// Owners register as client first, then create business post-login from /owner/create-business.
const PRICING_TIERS = [
  {
    id: 'esencial',
    name: 'Esencial',
    price: '$9.900',
    priceSuffix: '/mes',
    highlight: false,
    badge: null,
    cta: 'Probar gratis 30 días',
    ctaLink: '/register',
    ctaStyle: 'outline',
    desc: 'Para profesionales independientes que están empezando.',
    features: [
      '1 profesional',
      '50 turnos por mes',
      'Agenda online 24/7',
      'App móvil para clientes',
    ],
  },
  {
    id: 'asistente',
    name: 'Asistente',
    price: '$29.900',
    priceSuffix: '/mes',
    highlight: false,
    badge: null,
    cta: 'Probar gratis 30 días',
    ctaLink: '/register',
    ctaStyle: 'outline',
    desc: 'Para negocios que quieren automatizar la atención al cliente.',
    features: [
      'Hasta 3 profesionales',
      'Citas ilimitadas',
      'Asistente IA por WhatsApp y app',
      'Recordatorios automáticos',
      'Analytics básico',
    ],
  },
  {
    id: 'secretaria',
    name: 'Secretaria',
    price: '$59.900',
    priceSuffix: '/mes',
    highlight: true,
    badge: 'Más popular',
    cta: 'Probar gratis 30 días',
    ctaLink: '/register',
    ctaStyle: 'primary',
    desc: 'Para negocios en crecimiento con gestión de clientes.',
    features: [
      'Hasta 10 profesionales',
      'Citas ilimitadas',
      'Todo lo de Asistente',
      'Gestión de clientes y notas',
      'Membresías y créditos',
      'Cobro de señas (MercadoPago)',
      'Panel de estadísticas avanzado',
    ],
  },
  {
    id: 'oficina',
    name: 'Oficina',
    price: '$99.900',
    priceSuffix: '/mes',
    highlight: false,
    badge: null,
    cta: 'Probar gratis 30 días',
    ctaLink: '/register',
    ctaStyle: 'outline',
    desc: 'Para centros y franquicias con operación compleja.',
    features: [
      'Profesionales ilimitados',
      'Citas ilimitadas',
      'Todo lo de Secretaria',
      'Módulo de finanzas',
      'Multi-sucursal',
      'Soporte prioritario',
    ],
  },
];

// [UX-LOCK] Stats are honest, non-numeric claims — no fabricated data. CEO approved 2026-04-09
// 2026-04-11 night: CEO approved inline replacement of first stat with WhatsApp AI (Claude) stat
// for hackathon. Still honest, still non-numeric. "Reducir ausencias" moved to hero subtitle.
const STATS_HONEST = [
  { icon: <MessageCircle size={20} aria-hidden="true" />, label: 'Recepcionista AI por WhatsApp (Claude)' },
  { icon: <Globe size={20} aria-hidden="true" />, label: 'Reservas online las 24 hs' },
  { icon: <Clock size={20} aria-hidden="true" />, label: 'Configurá tu agenda en minutos' },
];

const FAQ_ITEMS = [
  {
    q: '¿Necesito tener conocimientos técnicos para usar VINDA?',
    a: 'No. VINDA está diseñado para ser simple y fácil de usar. Si podés usar WhatsApp, podés usar VINDA. El proceso de configuración inicial es rápido y guiado paso a paso.',
  },
  {
    q: '¿Mis clientes necesitan descargarse una app?',
    a: 'No es obligatorio. Tus clientes pueden reservar desde el navegador de su teléfono o computadora sin descargar nada. También ofrecemos app móvil para quienes prefieren tenerla instalada.',
  },
  {
    q: '¿Qué pasa si quiero cancelar el plan pago?',
    a: 'Podés cancelar cuando querés, sin penalidades ni contratos anuales. Te avisamos antes de que venza el trial para que decidas con tiempo. Conservás tus datos hasta que decidas exportarlos.',
  },
  {
    q: '¿Puedo probar VINDA antes de pagar?',
    a: 'Sí. Todos los planes incluyen 30 días gratis y no requieren tarjeta de crédito para empezar. También podés contactarnos por WhatsApp para una demostración personalizada.',
  },
  {
    q: '¿VINDA funciona para cualquier tipo de negocio de servicios?',
    a: 'Sí. VINDA está pensado para peluquerías, salones de belleza, estudios de pilates, consultorios, gimnasios, nutricionistas y cualquier negocio que trabaje con turnos o clases.',
  },
];

/* ── StarRating ─────────────────────────────────────────────────────── */
function StarRating({ value = 5, size = 16 }) {
  return (
    <div className="lp-stars" aria-label={`${value} de 5 estrellas`}>
      {[1, 2, 3, 4, 5].map((i) => (
        <Star
          key={i}
          size={size}
          fill={i <= value ? '#f59e0b' : 'none'}
          stroke={i <= value ? '#f59e0b' : 'currentColor'}
          strokeWidth={1.5}
        />
      ))}
    </div>
  );
}

/* ── FAQ Accordion Item — smooth max-height animation ────────────────── */
function FaqItem({ q, a }) {
  const [open, setOpen] = useState(false);
  return (
    <div className={`lp-faq-item${open ? ' lp-faq-item--open' : ''}`}>
      <button
        className="lp-faq-item__trigger"
        onClick={() => setOpen((v) => !v)}
        aria-expanded={open}
      >
        <span>{q}</span>
        <ChevronDown size={18} aria-hidden="true" className="lp-faq-item__chevron" />
      </button>
      {/* Always render answer — CSS max-height handles show/hide for smooth animation */}
      <p className="lp-faq-item__answer" aria-hidden={!open}>{a}</p>
    </div>
  );
}

/* ── Componente principal ────────────────────────────────────────────── */
function LandingPage() {
  const featuresRef = useRef(null);
  const [topReviews, setTopReviews] = useState([]);
  // Logo color from current theme (resolved after theme.js has set data-theme)
  const [logoColor, setLogoColor] = useState(() => getLogoColor());

  useEffect(() => {
    document.title = 'VINDA — Turnos inteligentes para tu negocio';
  }, []);

  useEffect(() => {
    getTopPublicReviews()
      .then((data) => { if (Array.isArray(data)) setTopReviews(data.slice(0, 3)); })
      .catch(() => {});
  }, []);

  // Sync logo color when theme attribute changes on <html>
  useEffect(() => {
    setLogoColor(getLogoColor());
    const observer = new MutationObserver(() => setLogoColor(getLogoColor()));
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] });
    return () => observer.disconnect();
  }, []);

  const scrollToFeatures = (e) => {
    e.preventDefault();
    featuresRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  };

  return (
    <div className="lp">
      {/* ── Navbar ── */}
      <nav className="lp-nav" aria-label="Navegación principal">
        <div className="lp-nav__inner">
          <a href="/" className="lp-nav__brand" aria-label="VINDA inicio">
            {/* [UX-LOCK] Usa LOGO_PRESET_BASE (VINDA LOGO) a 32px — CEO decision 2026-04-08 */}
            <VindaOrbitLoaderV3 {...LOGO_PRESET_BASE} size={32} color={logoColor} />
            <span className="lp-nav__wordmark">VINDA</span>
          </a>
          <div className="lp-nav__actions">
            <Link to="/pricing" className="lp-btn-ghost lp-nav__btn-pricing">
              Precios
            </Link>
            <Link to="/login" className="lp-btn-ghost lp-nav__btn-login">
              Iniciar sesión
            </Link>
            {/* [UX-LOCK] Single unified CTA → /register (toggle Cliente/Dueño inside). CEO 2026-04-25 */}
            <Link to="/register" className="lp-btn-primary">
              Registrate gratis <ChevronRight size={16} aria-hidden="true" />
            </Link>
          </div>
        </div>
      </nav>

      {/* ── B1 — Hero ── */}
      {/* [UX-LOCK] Radial gradient spotlight background — Ramp-inspired hero. CEO approved 2026-04-08 */}
      <section className="lp-hero">
        <div className="lp-hero__spotlight" aria-hidden="true" />
        <div className="lp-container">
          <div className="lp-hero__logo-wrap">
            <VindaOrbitLoaderV3 {...LOGO_PRESET_BASE} color={logoColor} />
          </div>

          {/* [UX-LOCK] Tagline aprobada por CEO 2026-04-08 — no cambiar sin aprobación */}
          <p className="lp-hero__tagline">
            La plataforma que facilita la gestión de tu agenda
          </p>

          <h1 className="lp-hero__headline">
            Turnos inteligentes<br />
            <span>para tu negocio</span>
          </h1>

          <p className="lp-hero__subtitle">
            Recepcionista AI por WhatsApp que confirma turnos, responde preguntas y reduce ausencias.<br className="lp-hero__br-desktop" />
            Simple, rápido, para tu negocio.
          </p>

          <div className="lp-hero__ctas">
            {/* [UX-LOCK] Single unified CTA → /register (consumer-first registration).
                CEO 2026-05-06 refactor: there is ONE public path. Owners register here as client first,
                then create their business post-login from their panel via "Crear empresa" CTA.
                Do NOT add a separate /registro-negocio link — that route was eliminated 2026-05-06 (Q4=eliminar). */}
            <Link to="/register" className="lp-hero__btn-main">
              Registrate gratis <ArrowRight size={18} aria-hidden="true" />
            </Link>
            <a
              href={WA_LINK}
              target="_blank"
              rel="noopener noreferrer"
              className="lp-hero__btn-secondary"
            >
              <MessageCircle size={17} aria-hidden="true" />
              Contactanos
            </a>
          </div>

          <p className="lp-hero__fine">
            30 días gratis · Sin tarjeta de crédito
          </p>
          {/* [UX-LOCK] Owner hint inline — CEO 2026-05-06 (Q2=A): single hero, no separate owner CTA.
              Copy explica que el path para dueños es: registrarse como cliente, después crear empresa post-login.
              Reemplaza el hint anterior que linkeaba a /registro-negocio (ruta eliminada). */}
          <p className="lp-hero__fine lp-hero__fine--owner-link">
            ¿Tenés un negocio? Registrate primero como cliente y después creás tu empresa desde tu panel.
          </p>

          {/* Stats bar — honest feature highlights, no fabricated numbers */}
          <div className="lp-hero__stats">
            {STATS_HONEST.map((s) => (
              <div key={s.label} className="lp-hero__stat">
                <span className="lp-hero__stat-icon" aria-hidden="true">{s.icon}</span>
                <span className="lp-hero__stat-label">{s.label}</span>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* ── Device frames — product preview placeholders ── */}
      <section className="lp-device-section" aria-label="Vista previa del producto">
        <div className="lp-container">
          <ScrollReveal>
            <p className="lp-section__eyebrow lp-section__eyebrow--center">
              La plataforma
            </p>
            <p className="lp-section__subtitle lp-section__subtitle--center">
              Gestión profesional desde cualquier dispositivo
            </p>
          </ScrollReveal>
          <div className="lp-device-frames">
            <ScrollReveal delay={0}>
              <DeviceBrowserFrame />
            </ScrollReveal>
            <ScrollReveal delay={150}>
              <DevicePhoneFrame />
            </ScrollReveal>
          </div>
        </div>
      </section>

      {/* ── B2 — Cómo funciona ── */}
      <section className="lp-section lp-section--alt" id="como-funciona">
        <div className="lp-container">
          {/* Left-aligned header with accent bar — varied from other sections */}
          <ScrollReveal>
            <div className="lp-section__header lp-section__header--left lp-section__header--accent-bar">
              <h2 className="lp-section__title">Empezá en 3 pasos simples</h2>
              <p className="lp-section__subtitle">
                Sin instalaciones complicadas. Sin curvas de aprendizaje largas.
              </p>
            </div>
          </ScrollReveal>

          <div className="lp-how-grid">
            {HOW_IT_WORKS.map((item, idx) => (
              <ScrollReveal key={item.step} delay={idx * 120}>
                <div className="lp-how-card">
                  <div className="lp-how-card__number">{item.step}</div>
                  <div className="lp-how-card__icon">{item.icon}</div>
                  <h3 className="lp-how-card__title">{item.title}</h3>
                  <p className="lp-how-card__desc">{item.desc}</p>
                  {idx < HOW_IT_WORKS.length - 1 && (
                    <div className="lp-how-card__connector" aria-hidden="true" />
                  )}
                </div>
              </ScrollReveal>
            ))}
          </div>
        </div>
      </section>

      {/* ── B3 — Features (Bento Grid) ── */}
      <section
        id="features"
        ref={featuresRef}
        className="lp-section"
      >
        <div className="lp-container">
          {/* Pill label style — different from other sections */}
          <ScrollReveal>
            <div className="lp-section__header">
              <span className="lp-section__label">Características</span>
              <h2 className="lp-section__title">Todo lo que necesitás, en un solo lugar</h2>
              <p className="lp-section__subtitle">
                Diseñado para negocios de servicios que quieren crecer sin complicaciones.
              </p>
            </div>
          </ScrollReveal>

          {/* Bento grid: asymmetric layout with mixed cell sizes */}
          <div className="lp-bento">
            {FEATURES_BENTO.map((f, idx) => (
              <ScrollReveal key={f.title} delay={idx * 70}>
                <div
                  className={`lp-bento-card lp-bento-card--${f.size}`}
                >
                  <div className="lp-bento-card__content">
                    <div className="lp-bento-card__icon">{f.icon}</div>
                    <div className="lp-bento-card__body">
                      <h3 className="lp-bento-card__title">{f.title}</h3>
                      <p className="lp-bento-card__desc">{f.desc}</p>
                    </div>
                  </div>
                  {f.size === 'large' && (
                    <div className="lp-bento-card__visual" aria-hidden="true">
                      <div className="lp-bento-card__device-frame">
                        <div className="lp-bento-card__device-bar">
                          <span className="lp-bento-card__device-dot" />
                          <span className="lp-bento-card__device-dot" />
                          <span className="lp-bento-card__device-dot" />
                        </div>
                        <div className="lp-bento-card__device-screen">
                          <div className="lp-bento-card__placeholder-icon">{f.placeholderIcon}</div>
                          <span className="lp-bento-card__placeholder-label">{f.placeholder}</span>
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              </ScrollReveal>
            ))}
          </div>
        </div>
      </section>

      {/* ── B4 — Pricing ── */}
      <section className="lp-section lp-section--alt" id="pricing">
        <div className="lp-container">
          <ScrollReveal>
            <div className="lp-section__header">
              <span className="lp-section__eyebrow">Precios</span>
              <h2 className="lp-section__title">Simple y transparente</h2>
              <p className="lp-section__subtitle">
                Sin contratos anuales. Sin sorpresas. Cancelás cuando querés.
              </p>
            </div>
          </ScrollReveal>

          <div className="lp-pricing-grid">
            {PRICING_TIERS.map((tier, idx) => (
              <ScrollReveal key={tier.id} delay={idx * 100}>
              <div
                className={`lp-pricing-tier${tier.highlight ? ' lp-pricing-tier--featured' : ''}`}
              >
                {tier.badge && (
                  <div className="lp-pricing-tier__badge">{tier.badge}</div>
                )}

                <div className="lp-pricing-tier__header">
                  <h3 className="lp-pricing-tier__name">{tier.name}</h3>
                  <p className="lp-pricing-tier__desc">{tier.desc}</p>
                </div>

                <div className="lp-pricing-tier__price-block">
                  <div className="lp-pricing-tier__price">
                    {tier.price}
                    {tier.priceSuffix && (
                      <span className="lp-pricing-tier__suffix">{tier.priceSuffix}</span>
                    )}
                  </div>
                </div>

                <ul className="lp-pricing-tier__features">
                  {tier.features.map((feat) => (
                    <li key={feat}>
                      <Check size={16} aria-hidden="true" />
                      {feat}
                    </li>
                  ))}
                </ul>

                {tier.ctaStyle === 'primary' ? (
                  <a
                    href={tier.ctaLink}
                    target={tier.ctaLink.startsWith('http') ? '_blank' : undefined}
                    rel={tier.ctaLink.startsWith('http') ? 'noopener noreferrer' : undefined}
                    className="lp-pricing-tier__cta lp-pricing-tier__cta--primary"
                  >
                    {tier.cta}
                  </a>
                ) : tier.ctaLink.startsWith('http') ? (
                  <a
                    href={tier.ctaLink}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="lp-pricing-tier__cta lp-pricing-tier__cta--outline"
                  >
                    {tier.cta}
                  </a>
                ) : (
                  <Link to={tier.ctaLink} className="lp-pricing-tier__cta lp-pricing-tier__cta--outline">
                    {tier.cta}
                  </Link>
                )}
              </div>
              </ScrollReveal>
            ))}
          </div>

          <p className="lp-pricing-footer-note">
            Todos los planes incluyen acceso a la app para clientes y profesionales.
            Sin tarjeta de crédito requerida para empezar.
          </p>
        </div>
      </section>

      {/* ── B5 — Social proof / Testimonios ── */}
      <section className="lp-section">
        <div className="lp-container">
          {/* Quote icon style header — centered with large quote mark */}
          <ScrollReveal>
            <div className="lp-section__header lp-section__header--quote">
              {topReviews.length > 0 && (
                <span className="lp-section__quote-icon" aria-hidden="true">"</span>
              )}
              <h2 className="lp-section__title">
                {topReviews.length > 0 ? 'Negocios reales, resultados reales' : 'Diseñado junto a dueños reales'}
              </h2>
              <p className="lp-section__subtitle">
                {topReviews.length > 0
                  ? 'Opiniones verificadas de clientes que reservaron a través de VINDA.'
                  : 'Diseñado junto a 8 dueños de negocios argentinos en peluquerías, pilates, consultorios y más.'}
              </p>
            </div>
          </ScrollReveal>

          {topReviews.length > 0 ? (
            <div className="lp-testimonials">
              {topReviews.map((review, idx) => (
                <ScrollReveal key={review.id ?? idx} delay={idx * 100}>
                <div className="lp-testimonial-card">
                  <div className="lp-testimonial-card__header">
                    <StarRating value={review.rating ?? 5} size={15} />
                    <span className="lp-testimonial-card__badge">Reserva Verificada</span>
                  </div>
                  <p className="lp-testimonial-card__text">
                    "{review.comment
                      ? review.comment.length > 150
                        ? review.comment.slice(0, 150) + '…'
                        : review.comment
                      : 'Excelente experiencia.'}"
                  </p>
                  <div className="lp-testimonial-card__footer">
                    <span className="lp-testimonial-card__name">
                      {review.clientName ?? 'Cliente verificado'}
                    </span>
                    {review.companyName && (
                      <span className="lp-testimonial-card__company">· {review.companyName}</span>
                    )}
                  </div>
                </div>
                </ScrollReveal>
              ))}
            </div>
          ) : (
            /* Testimonios parafraseados de 8 entrevistas reales — no son reviews verificadas */
            <ScrollReveal delay={100}>
            <div className="lp-testimonials">
              {[
                {
                  name: 'Dueño de estudio de pilates',
                  location: 'Buenos Aires',
                  text: 'Necesitaba dejar de responder WhatsApps a las 11 de la noche. VINDA lo resolvió.',
                },
                {
                  name: 'Nutricionista',
                  location: 'CABA',
                  text: 'Mis pacientes empezaron a reservar solos sin que yo tenga que coordinar nada.',
                },
              ].map((t, idx) => (
                <div className="lp-testimonial-card" key={idx}>
                  <div className="lp-testimonial-card__header">
                    <StarRating value={5} size={15} />
                  </div>
                  <p className="lp-testimonial-card__text">"{t.text}"</p>
                  <div className="lp-testimonial-card__footer">
                    <span className="lp-testimonial-card__name">{t.name}</span>
                    <span className="lp-testimonial-card__company">· {t.location}</span>
                  </div>
                </div>
              ))}
            </div>
            <div className="lp-social-proof" style={{ marginTop: '2rem' }}>
              <div className="lp-social-proof__industries">
                {[
                  { icon: <Smartphone size={20} />, label: 'Peluquerías' },
                  { icon: <Users size={20} />, label: 'Estudios de pilates' },
                  { icon: <Shield size={20} />, label: 'Consultorios' },
                  { icon: <Calendar size={20} />, label: 'Salones de belleza' },
                  { icon: <BarChart2 size={20} />, label: 'Nutricionistas' },
                  { icon: <Clock size={20} />, label: 'Gimnasios' },
                ].map((industry) => (
                  <div className="lp-social-proof__industry" key={industry.label}>
                    <span className="lp-social-proof__industry-icon">{industry.icon}</span>
                    <span className="lp-social-proof__industry-label">{industry.label}</span>
                  </div>
                ))}
              </div>
              <p className="lp-social-proof__cta">
                ¿Querés ser uno de los primeros?{' '}
                <a href={WA_LINK} target="_blank" rel="noopener noreferrer" className="lp-social-proof__link">
                  Hablanos por WhatsApp
                </a>
              </p>
            </div>
            </ScrollReveal>
          )}
        </div>
      </section>

      {/* ── B6 — FAQ ── */}
      <section className="lp-section lp-section--alt" id="faq">
        <div className="lp-container">
          {/* Left-aligned large header with inline subtitle — varied style */}
          <ScrollReveal>
            <div className="lp-section__header lp-section__header--faq">
              <div>
                <h2 className="lp-section__title">¿Tenés dudas?</h2>
                <p className="lp-section__subtitle">
                  Si no encontrás lo que buscás, escribinos por WhatsApp.
                </p>
              </div>
              <div className="lp-section__faq-meta">
                <a
                  href={WA_LINK}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="lp-hero__btn-secondary lp-hero__btn-secondary--sm"
                >
                  <MessageCircle size={15} aria-hidden="true" />
                  WhatsApp
                </a>
              </div>
            </div>
          </ScrollReveal>

          <div className="lp-faq">
            {FAQ_ITEMS.map((item, idx) => (
              <ScrollReveal key={item.q} delay={idx * 50}>
                <FaqItem q={item.q} a={item.a} />
              </ScrollReveal>
            ))}
          </div>
        </div>
      </section>

      {/* ── B7 — CTA Final ── */}
      <section className="lp-cta-final">
        <div className="lp-cta-final__glow" aria-hidden="true" />
        <div className="lp-container">
          <ScrollReveal>
          <h2 className="lp-cta-final__title">
            ¿Listo para transformar tu negocio?
          </h2>
          <p className="lp-cta-final__subtitle">
            Sé uno de los primeros negocios en usar VINDA.
          </p>
          </ScrollReveal>
          <ScrollReveal delay={150}>
          <div className="lp-cta-final__actions">
            {/* [UX-LOCK] Unified CTA → /register, no split flow. CEO 2026-04-25 */}
            <Link to="/register" className="lp-cta-final__btn-main">
              Registrate gratis <ArrowRight size={20} aria-hidden="true" />
            </Link>
            <a
              href={WA_LINK}
              target="_blank"
              rel="noopener noreferrer"
              className="lp-cta-final__btn-wa"
            >
              <MessageCircle size={18} aria-hidden="true" />
              Hablar por WhatsApp
            </a>
          </div>
          <span className="lp-cta-final__fine">
            30 días gratis · Sin tarjeta de crédito · Cancelás cuando querés
          </span>
          </ScrollReveal>
        </div>
      </section>

      {/* ── B8 — Footer ── */}
      <footer className="lp-footer">
        <div className="lp-footer__inner">
          <div className="lp-footer__brand-col">
            <div className="lp-footer__brand">
              {/* [UX-LOCK] Usa LOGO_PRESET_BASE (VINDA LOGO) a 24px — CEO decision 2026-04-08 */}
              <VindaOrbitLoaderV3 {...LOGO_PRESET_BASE} size={24} color={logoColor} />
              <span className="lp-footer__wordmark">VINDA</span>
            </div>
            <p className="lp-footer__tagline">Hecho en Argentina 🇦🇷 · Powered by Claude AI (Anthropic)</p>
          </div>

          <nav className="lp-footer__links" aria-label="Links del pie">
            <Link to="/pricing" className="lp-footer__link">Precios</Link>
            <Link to="/ayuda" className="lp-footer__link">Ayuda</Link>
            <Link to="/terms" className="lp-footer__link">Términos</Link>
            <Link to="/privacy" className="lp-footer__link">Privacidad</Link>
            <a
              href={WA_LINK}
              target="_blank"
              rel="noopener noreferrer"
              className="lp-footer__link"
            >
              Contacto
            </a>
          </nav>

          {/* F960 AFIP: DataFiscal badge — landing is a primary commercial page */}
          <DataFiscalBadge theme="dark" />
          <span className="lp-footer__copy">© 2026 VINDA. Todos los derechos reservados.</span>
        </div>
      </footer>
    </div>
  );
}

export default LandingPage;
