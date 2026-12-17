import useSWR from 'swr';
import { getScheduleSets } from '../services/api/scheduleSetAPI';

/**
 * Hook personalizado para obtener Schedule Sets usando SWR
 * Maneja cache, revalidación automática y estados de carga/error
 * 
 * @param {number} professionalId - ID del profesional
 * @param {number} companyId - ID de la empresa
 * @param {object} options - Opciones adicionales de SWR
 * @returns {object} { scheduleSets, isLoading, isError, mutate }
 */
export const useScheduleSets = (professionalId, companyId, options = {}) => {
  // Construir key única para el cache de SWR
  const key = professionalId && companyId 
    ? ['schedule-sets', professionalId, companyId]
    : null;

  // Función fetcher que SWR ejecutará
  const fetcher = () => getScheduleSets(professionalId, companyId);

  // Opciones por defecto de SWR
  const swrOptions = {
    revalidateOnFocus: false, // No revalidar al enfocar la ventana
    revalidateOnReconnect: true, // Sí revalidar al reconectar
    dedupingInterval: 2000, // Evitar requests duplicados en 2 segundos
    ...options // Permitir override de opciones
  };

  // Ejecutar SWR
  const { data, error, mutate, isValidating } = useSWR(key, fetcher, swrOptions);

  return {
    scheduleSets: data || [],
    isLoading: !error && !data && key !== null, // Si no hay key, no está cargando
    isError: error,
    isValidating,
    mutate // Función para revalidar manualmente o actualizar cache
  };
};

/**
 * Hook para obtener un Schedule Set específico por ID
 * No usa SWR ya que no necesitamos cache para queries únicas
 */
export const useScheduleSet = () => {
  // Este hook podría implementarse con SWR si se necesita
  // Por ahora retornamos null para usar la API directamente
  return null;
};

export default useScheduleSets;
