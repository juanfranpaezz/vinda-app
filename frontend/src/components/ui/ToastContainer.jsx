import React from 'react';
import Toast from './Toast';

const ToastContainer = ({ toasts = [], removeToast }) => {
  return (
    // BUG-6 fix 2026-05-17: usa token var(--z-toast) = 500 (> header sticky z-index 100). Reemplaza
    // hardcoded 10000 del parche 2026-05-12. Cada Toast hijo tiene position:fixed + zIndex propio
    // también vía token; el contenedor agrupa visualmente pero cada toast escapa al root stacking context.
    // Nota: comentario JSX {/* */} antes del elemento raíz rompe el parser Babel — usar comentario JS //
    <div className="fixed top-4 right-4 space-y-2" style={{ zIndex: 'var(--z-toast)' }}>
      {Array.isArray(toasts) && toasts.map((toast) => (
        <Toast
          key={toast.id}
          message={toast.message}
          type={toast.type}
          duration={toast.duration}
          onClose={() => removeToast(toast.id)}
        />
      ))}
    </div>
  );
};

export default ToastContainer;

