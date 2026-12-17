/**
 * Normaliza el email antes de enviarlo al backend.
 * El usuario debe ingresar su email completo (con dominio).
 *
 * @param {string} email - Email ingresado por el usuario
 * @returns {string} - Email con espacios eliminados y en minúsculas
 */
export const processEmailForBackend = (email) => {
  if (!email) return email;
  return email.trim().toLowerCase();
};

export default processEmailForBackend;

