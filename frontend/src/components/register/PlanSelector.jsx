import React, { useState } from 'react';
import PlanComparisonModal from './PlanComparisonModal';

/**
 * PlanSelector — dropdown to pick an owner plan + link to comparison modal.
 *
 * [UX-LOCK] Default option is "Aún no lo decido" (null value) — keeps registration friction low.
 * Plan choice is FINAL during company-setup wizard (PlanSelectionStep), not at register.
 * Reason: avoid abandonment in the registration step. CEO decision 2026-04-25.
 *
 * Props:
 * - value: 'ESENCIAL' | 'ASISTENTE' | 'SECRETARIA' | 'OFICINA' | null
 * - onChange: (planId | null) => void
 */
const PlanSelector = ({ value, onChange, disabled = false }) => {
  const [showModal, setShowModal] = useState(false);

  return (
    <div className="ureg-plan-section">
      <label htmlFor="ureg-plan" className="ureg-plan-label">
        Plan
      </label>
      <select
        id="ureg-plan"
        className="ureg-plan-select"
        value={value || ''}
        onChange={(e) => onChange(e.target.value || null)}
        disabled={disabled}
        aria-describedby="ureg-plan-help-text"
      >
        <option value="">Aún no lo decido</option>
        <option value="ESENCIAL">ESENCIAL — $9.900/mes</option>
        <option value="ASISTENTE">ASISTENTE — $29.900/mes</option>
        <option value="SECRETARIA">SECRETARIA — $59.900/mes (Más popular)</option>
        <option value="OFICINA">OFICINA — $99.900/mes</option>
      </select>
      <button
        type="button"
        className="ureg-plan-help"
        id="ureg-plan-help-text"
        onClick={() => setShowModal(true)}
        disabled={disabled}
      >
        ¿Cuál me conviene?
      </button>

      <PlanComparisonModal
        isOpen={showModal}
        onClose={() => setShowModal(false)}
        onChoose={(planId) => onChange(planId)}
      />
    </div>
  );
};

export default PlanSelector;
