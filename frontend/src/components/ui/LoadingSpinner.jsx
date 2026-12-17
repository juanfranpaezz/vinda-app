import React from 'react';
import VindaOrbitLoaderV3 from '../VindaOrbitLoaderV3';
import { useVindaLoaderPreset } from '../../hooks/useVindaLoaderPreset';

const SIZE_MAP = {
  sm: 32,
  md: 80,
  lg: 96,
  xl: 120,
};

/**
 * Indicador de carga que usa el logo VINDA (preset "VINDA DEFINITIVO" desde la API).
 * Si el preset no está en BD o falla la petición, usa configuración por defecto.
 */
const LoadingSpinner = ({ size = 'md', className = '' }) => {
  const { config } = useVindaLoaderPreset();
  const pixelSize = SIZE_MAP[size] ?? SIZE_MAP.md;

  const loaderProps = {
    ...config,
    size: pixelSize,
    fullscreen: false,
  };

  return (
    <div
      className={className}
      style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }}
    >
      <VindaOrbitLoaderV3 {...loaderProps} />
    </div>
  );
};

/**
 * Bloque centrado con el logo VINDA (preset VINDA DEFINITIVO).
 * Usar en pantallas y secciones donde antes había texto plano de espera.
 */
export function LoadingSpinnerBlock({
  size = 'lg',
  minHeight = 'min(50vh, 360px)',
  className = '',
  padding = '2rem',
}) {
  return (
    <div
      className={className}
      role="status"
      aria-label="Cargando"
      style={{
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        padding,
        minHeight,
      }}
    >
      <LoadingSpinner size={size} />
    </div>
  );
}

export default LoadingSpinner;
