/**
 * Confirm dialog global — mismo patrón que showToast.
 * Se inicializa en App.jsx con initShowConfirm(fn).
 * Uso: const confirmed = await showConfirm('¿Eliminar?');
 */

let showConfirmFn = null;

export const initShowConfirm = (fn) => {
  showConfirmFn = fn;
};

/**
 * Muestra un dialog de confirmación y retorna una Promise<boolean>.
 * @param {string} message - Mensaje principal
 * @param {object} options - { title, confirmText, cancelText, danger }
 */
export const showConfirm = (message, options = {}) => {
  if (!showConfirmFn) {
    return Promise.resolve(window.confirm(message));
  }
  return showConfirmFn(message, options);
};
