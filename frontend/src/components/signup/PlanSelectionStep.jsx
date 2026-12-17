// Plan at END of wizard per D1 2026-04-19 — IKEA effect + sunk cost after 8-10min configuring business
import React from 'react';
import { Check } from 'lucide-react';
import './PlanSelectionStep.css';

const PLANS = [
  {
    id: 'ESENCIAL',
    name: 'Esencial',
    tagline: 'Para profesionales independientes que están empezando.',
    price: '$9.900',
    priceSuffix: '/mes',
    priceNote: '30 días gratis · Podés guardar tu tarjeta para que no se corte',
    featured: false,
    badge: null,
    features: [
      '1 profesional',
      '50 turnos por mes',
      'Agenda online 24/7',
      'Link de reserva propio',
      'App móvil para clientes',
    ],
  },
  {
    id: 'ASISTENTE',
    name: 'Asistente',
    tagline: 'Para negocios que quieren automatizar la atención al cliente.',
    price: '$29.900',
    priceSuffix: '/mes',
    priceNote: '30 días gratis · Podés guardar tu tarjeta para que no se corte',
    featured: false,
    badge: null,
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
    id: 'SECRETARIA',
    name: 'Secretaria',
    tagline: 'Para negocios en crecimiento con gestión de clientes.',
    price: '$59.900',
    priceSuffix: '/mes',
    priceNote: '30 días gratis · Podés guardar tu tarjeta para que no se corte',
    featured: true,
    badge: 'Más popular',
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
    id: 'OFICINA',
    name: 'Oficina',
    tagline: 'Para centros y franquicias con operación compleja.',
    price: '$99.900',
    priceSuffix: '/mes',
    priceNote: '30 días gratis · Podés guardar tu tarjeta para que no se corte',
    featured: false,
    badge: null,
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

// Props: value (plan id string), onSelect(planId)
function PlanSelectionStep({ value, onSelect }) {
  return (
    <div className="pss">
      <p className="pss__intro">
        Tu negocio ya está configurado. Ahora elegí el plan con el que querés arrancar.
        Todos incluyen <strong>30 días gratis</strong> — cambiás cuando quieras.
      </p>

      <div className="pss__grid">
        {PLANS.map((plan) => {
          const selected = value === plan.id;
          return (
            <button
              key={plan.id}
              type="button"
              onClick={() => onSelect(plan.id)}
              className={`pss__card${selected ? ' pss__card--selected' : ''}${plan.featured ? ' pss__card--featured' : ''}`}
              aria-pressed={selected}
            >
              {plan.badge && (
                <span className="pss__badge">{plan.badge}</span>
              )}
              {selected && (
                <span className="pss__check-icon" aria-hidden="true">
                  <Check size={16} />
                </span>
              )}

              <h4 className="pss__name">{plan.name}</h4>
              <p className="pss__tagline">{plan.tagline}</p>

              <div className="pss__price-block">
                <span className="pss__price">{plan.price}</span>
                <span className="pss__price-suffix">{plan.priceSuffix}</span>
              </div>
              <p className="pss__price-note">{plan.priceNote}</p>

              <ul className="pss__features">
                {plan.features.map((feat) => (
                  <li key={feat}>
                    <Check size={14} aria-hidden="true" />
                    {feat}
                  </li>
                ))}
              </ul>
            </button>
          );
        })}
      </div>

      <p className="pss__footer-note">
        Podés cambiar de plan en cualquier momento desde tu panel de facturación.
      </p>
    </div>
  );
}

export default PlanSelectionStep;
