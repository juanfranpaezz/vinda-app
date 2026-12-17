// Utilidad para manejar toasts globalmente
let toastId = 0;
let toasts = [];
let setToasts = null;

export const initToast = (setToastsState) => {
  setToasts = setToastsState;
};

export const showToast = (message, type = 'info', duration = 3000) => {
  if (!setToasts) {
    console.warn('Toast no inicializado. Llama a initToast primero.');
    return;
  }

  const id = toastId++;
  const toast = { id, message, type, duration };

  setToasts((prev) => [...prev, toast]);

  return id;
};

export const removeToast = (id) => {
  if (!setToasts) return;
  setToasts((prev) => prev.filter((toast) => toast.id !== id));
};

