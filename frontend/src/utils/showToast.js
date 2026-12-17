// Helper para mostrar toasts desde cualquier parte de la aplicación
// Esto se inicializa en App.jsx

let showToastFn = null;

export const initShowToast = (fn) => {
  showToastFn = fn;
};

export const showToast = (message, type = 'info', duration = 3000) => {
  if (showToastFn) {
    showToastFn(message, type, duration);
  } else {
    console.warn('showToast no inicializado');
  }
};

