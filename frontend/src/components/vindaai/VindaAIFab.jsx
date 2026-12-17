import React, { useState, useEffect, lazy, Suspense } from 'react';
import { useVindaAIContext } from './VindaAIContext';
// NEW-03 W-B10b: privacy-mode crash protection
import { safeGetItem, safeSetItem } from '../../utils/safeLocalStorage';
import './VindaAI.css';

const VindaAIChatModal = lazy(() => import('./VindaAIChatModal'));

const VISIT_KEY = 'vinda_ai_fab_visits';
const PULSE_MAX_VISITS = 3;

/**
 * Floating Action Button for VINDA AI.
 * Bottom-right, navy #0f3a5a, sparkle icon.
 * Shows pulse animation on first 3 visits.
 */
const VindaAIFab = () => {
  const { screenContext } = useVindaAIContext();
  const [isOpen, setIsOpen] = useState(false);
  const [shouldPulse, setShouldPulse] = useState(false);

  useEffect(() => {
    const visits = parseInt(safeGetItem(VISIT_KEY) || '0', 10);
    if (visits < PULSE_MAX_VISITS) {
      setShouldPulse(true);
      safeSetItem(VISIT_KEY, String(visits + 1));
    }
  }, []);

  const handleOpen = () => {
    setIsOpen(true);
    setShouldPulse(false);
  };

  return (
    <>
      <button
        className={`vindaai-fab${shouldPulse ? ' vindaai-fab--pulse' : ''}`}
        onClick={handleOpen}
        aria-label="Abrir asistente VINDA AI"
        type="button"
      >
        {/* Sparkle / chat icon */}
        <svg
          width="28"
          height="28"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="2"
          strokeLinecap="round"
          strokeLinejoin="round"
          aria-hidden="true"
        >
          <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z" />
          <path d="M12 7v0.01" />
          <path d="M8 11v0.01" />
          <path d="M16 11v0.01" />
        </svg>
      </button>

      {isOpen && (
        <Suspense fallback={null}>
          <VindaAIChatModal isOpen={isOpen} onClose={() => setIsOpen(false)} screenContext={screenContext} />
        </Suspense>
      )}
    </>
  );
};

export default VindaAIFab;
