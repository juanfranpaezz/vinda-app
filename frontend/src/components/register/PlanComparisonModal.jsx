import React, { useEffect } from 'react';

// Plan data mirrors PlanSelectionStep.jsx + LandingPage.jsx PRICING_TIERS.
// Kept inline here to avoid coupling unified register to wizard internals; if pricing changes,
// update both this file and PlanSelectionStep.jsx (keep in sync — single source of truth would
// require a shared module, deferred per scope).
const PLANS_SUMMARY = [
  {
    id: 'ESENCIAL',
    name: 'Esencial',
    price: '$9.900',
    suffix: '/mes',
    featured: false,
    badge: null,
    keyFeatures: [
      '1 profesional',
      '50 turnos por mes',
      'Agenda online 24/7',
      'App móvil para clientes',
    ],
  },
  {
    id: 'ASISTENTE',
    name: 'Asistente',
    price: '$29.900',
    suffix: '/mes',
    featured: false,
    badge: null,
    keyFeatures: [
      'Hasta 3 profesionales',
      'Turnos ilimitados',
      'Asistente IA por WhatsApp',
      'Recordatorios automáticos',
      'Analytics básico',
    ],
  },
  {
    id: 'SECRETARIA',
    name: 'Secretaria',
    price: '$59.900',
    suffix: '/mes',
    featured: true,
    badge: 'Más popular',
    keyFeatures: [
      'Hasta 10 profesionales',
      'Todo lo de Asistente',
      'Gestión de clientes y notas',
      'Membresías y créditos',
      'Cobro de señas (MercadoPago)',
      'Estadísticas avanzadas',
    ],
  },
  {
    id: 'OFICINA',
    name: 'Oficina',
    price: '$99.900',
    suffix: '/mes',
    featured: false,
    badge: null,
    keyFeatures: [
      'Profesionales ilimitados',
      'Todo lo de Secretaria',
      'Módulo de finanzas',
      'Multi-sucursal',
      'Soporte prioritario',
    ],
  },
];

/**
 * PlanComparisonModal — comparison table for the 4 owner plans.
 *
 * Triggered from PlanSelector ("¿Cuál me conviene?" link).
 * On "Elegir [plan]" click → calls onChoose(planId) and closes via onClose().
 * Esc key + overlay click also close.
 *
 * Accessibility: role="dialog", aria-modal, focus trap kept simple (Esc closes).
 */
const PlanComparisonModal = ({ isOpen, onClose, onChoose }) => {
  // Close on Esc — predictable for keyboard users
  useEffect(() => {
    if (!isOpen) return;
    const handleKey = (e) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', handleKey);
    // Lock body scroll while modal open — avoids background scroll on iOS
    const prev = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.removeEventListener('keydown', handleKey);
      document.body.style.overflow = prev;
    };
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  return (
    <div
      className="ureg-modal-overlay"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-labelledby="ureg-plan-modal-title"
    >
      <div
        className="ureg-modal"
        onClick={(e) => e.stopPropagation()} /* prevent overlay-close when clicking inside */
      >
        <div className="ureg-modal__header">
          <h3 id="ureg-plan-modal-title" className="ureg-modal__title">
            Comparativa de planes
          </h3>
          <button
            type="button"
            className="ureg-modal__close"
            onClick={onClose}
            aria-label="Cerrar comparativa"
          >
            ×
          </button>
        </div>

        <div className="ureg-modal__grid">
          {PLANS_SUMMARY.map((plan) => (
            <div
              key={plan.id}
              className={`ureg-modal__plan${plan.featured ? ' ureg-modal__plan--featured' : ''}`}
            >
              {plan.badge && (
                <span className="ureg-modal__plan-badge">{plan.badge}</span>
              )}
              <h4 className="ureg-modal__plan-name">{plan.name}</h4>
              <div className="ureg-modal__plan-price">
                {plan.price}
                <span className="ureg-modal__plan-suffix">{plan.suffix}</span>
              </div>
              <ul className="ureg-modal__plan-features">
                {plan.keyFeatures.map((f) => (
                  <li key={f}>{f}</li>
                ))}
              </ul>
              <button
                type="button"
                className="ureg-modal__choose"
                onClick={() => {
                  onChoose(plan.id);
                  onClose();
                }}
              >
                Elegir {plan.name}
              </button>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

export default PlanComparisonModal;
